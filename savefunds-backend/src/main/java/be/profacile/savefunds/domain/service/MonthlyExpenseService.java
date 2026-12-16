package be.profacile.savefunds.domain.service;

import be.profacile.savefunds.domain.entity.User;
import be.profacile.savefunds.domain.enums.AccountantClientAccessStatus;
import be.profacile.savefunds.domain.enums.Role;
import be.profacile.savefunds.domain.repository.AccountantClientAccessRepository;
import be.profacile.savefunds.domain.repository.CompanyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
@RequiredArgsConstructor
public class MonthlyExpenseService {
    private static final String COLUMNS = """
            id, expense_date, description, amount, original_name, status, review_note,
            document_kind, vat_base, vat_amount, deductible_vat, vat_revision
            """;
    private static final RowMapper<Expense> EXPENSE = (row, index) -> new Expense(
            row.getLong("id"), row.getObject("expense_date", LocalDate.class), row.getString("description"),
            row.getBigDecimal("amount"), row.getString("original_name"), row.getString("status"),
            row.getString("review_note"), DocumentKind.valueOf(row.getString("document_kind")),
            row.getBigDecimal("vat_base"), row.getBigDecimal("vat_amount"), row.getBigDecimal("deductible_vat"),
            row.getInt("vat_revision"));

    private final JdbcTemplate jdbc;
    private final CompanyRepository companies;
    private final AccountantClientAccessRepository accesses;

    public record Expense(long id, LocalDate date, String description, BigDecimal amount,
                          String originalName, String status, String reviewNote, DocumentKind kind,
                          BigDecimal vatBase, BigDecimal vatAmount, BigDecimal deductibleVat, int vatRevision) {}

    public enum DocumentKind {
        ACHAT(false, false), VENTE(true, false), AVOIR_ACHAT(false, true), AVOIR_VENTE(true, true);

        private final boolean sale;
        private final boolean credit;

        DocumentKind(boolean sale, boolean credit) {
            this.sale = sale;
            this.credit = credit;
        }

        private BigDecimal signed(BigDecimal value) {
            return credit ? value.negate() : value;
        }
    }

    public record VatDetails(DocumentKind kind, BigDecimal base, BigDecimal vat) {
        private void validate(BigDecimal gross) {
            if (kind == null || (base == null) != (vat == null)
                    || base != null && (!validVatAmount(base) || !validVatAmount(vat)
                    || money(base).add(money(vat)).compareTo(gross) != 0)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Renseignez le type et, si disponibles, la base HTVA et la TVA dont la somme égale le montant TTC.");
            }
        }

        private String auditDetails() {
            return base == null ? kind.name()
                    : kind + " · HTVA " + money(base).toPlainString() + " EUR · TVA " + money(vat).toPlainString() + " EUR";
        }
    }

    public record VatTotals(BigDecimal base, BigDecimal invoicedVat, BigDecimal confirmedDeduction) {}

    public record VatSummary(LocalDate start, LocalDate end, VatTotals sales, VatTotals purchases,
                             long missingAmounts, long missingOriginals, long deductionToReview,
                             long documentsToReview, List<Expense> documents) {}

    public record Original(String name, byte[] content) {}

    public record Event(String type, String note, OffsetDateTime time) {}

    public boolean requireAccess(User user, long companyId) {
        var company = companies.findById(companyId).orElseThrow(MonthlyExpenseService::notFound);
        boolean owner = company.getUserId().equals(user.getId());
        if (owner || user.getRole() == Role.COMPTABLE && accesses.findByAccountantIdAndCompanyId(user.getId(), companyId)
                .filter(access -> access.getStatus() == AccountantClientAccessStatus.ACTIVE).isPresent()) {
            return owner;
        }
        throw notFound();
    }

    public List<Expense> list(User user, long companyId, YearMonth month) {
        requireAccess(user, companyId);
        return list(companyId, month);
    }

    public VatSummary vatSummary(User user, long companyId, YearMonth month, boolean quarter) {
        requireAccess(user, companyId);
        YearMonth firstMonth = quarter ? month.withMonth((month.getMonthValue() - 1) / 3 * 3 + 1) : month;
        LocalDate start = firstMonth.atDay(1);
        LocalDate endExclusive = firstMonth.plusMonths(quarter ? 3 : 1).atDay(1);
        List<Expense> documents = list(companyId, start, endExclusive);
        return new VatSummary(start, endExclusive.minusDays(1), vatTotals(documents, true), vatTotals(documents, false),
                documents.stream().filter(document -> document.vatBase() == null).count(),
                documents.stream().filter(document -> document.originalName() == null).count(),
                documents.stream().filter(document -> !document.kind().sale && document.vatAmount() != null
                        && document.deductibleVat() == null).count(),
                documents.stream().filter(document -> !"VALIDE".equals(document.status())).count(), documents);
    }

    private static VatTotals vatTotals(List<Expense> documents, boolean sales) {
        BigDecimal base = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        BigDecimal confirmed = BigDecimal.ZERO;
        for (Expense document : documents) {
            if (document.kind().sale == sales && document.vatBase() != null) {
                base = base.add(document.kind().signed(document.vatBase()));
                vat = vat.add(document.kind().signed(document.vatAmount()));
                if (document.deductibleVat() != null) {
                    confirmed = confirmed.add(document.kind().signed(document.deductibleVat()));
                }
            }
        }
        return new VatTotals(base, vat, confirmed);
    }

    @Transactional
    public void add(User user, long companyId, LocalDate date, String description, BigDecimal amount, Original original,
                    VatDetails vat) {
        requireOwner(user, companyId);
        vat.validate(amount);
        var key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO monthly_expenses (company_id, expense_date, description, amount, original_name,
                        original_content, document_kind, vat_base, vat_amount)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, new String[]{"id"});
            statement.setLong(1, companyId);
            statement.setObject(2, date);
            statement.setString(3, description);
            statement.setBigDecimal(4, money(amount));
            statement.setString(5, original == null ? null : original.name());
            statement.setBytes(6, original == null ? null : original.content());
            statement.setString(7, vat.kind().name());
            statement.setBigDecimal(8, money(vat.base()));
            statement.setBigDecimal(9, money(vat.vat()));
            return statement;
        }, key);
        event(Objects.requireNonNull(key.getKey()).longValue(), user, "TRANSMIS", vat.auditDetails());
    }

    @Transactional
    public void updateVat(User user, long companyId, long id, VatDetails vat, int revision) {
        requireOwner(user, companyId);
        Expense document = jdbc.query("SELECT " + COLUMNS + " FROM monthly_expenses WHERE company_id = ? AND id = ?",
                EXPENSE, companyId, id).stream().findFirst().orElseThrow(MonthlyExpenseService::notFound);
        vat.validate(document.amount());
        if (document.vatRevision() == revision && document.kind() == vat.kind()
                && sameAmount(document.vatBase(), vat.base()) && sameAmount(document.vatAmount(), vat.vat())) {
            return;
        }
        int changed = jdbc.update("""
                UPDATE monthly_expenses SET document_kind = ?, vat_base = ?, vat_amount = ?, deductible_vat = NULL,
                    vat_revision = vat_revision + 1,
                    review_note = CASE WHEN status = 'VALIDE' THEN NULL ELSE review_note END,
                    status = CASE WHEN status = 'VALIDE' THEN 'TRANSMIS' ELSE status END
                WHERE company_id = ? AND id = ? AND vat_revision = ?
                """, vat.kind().name(), money(vat.base()), money(vat.vat()), companyId, id, revision);
        requireChange(changed);
        event(id, user, "TVA_MODIFIEE", vat.auditDetails());
    }

    @Transactional
    public void complete(User user, long companyId, long id, String note, Original original) {
        requireOwner(user, companyId);
        if (note == null && original == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ajoutez un justificatif ou une réponse.");
        }
        // Keep the original file intact after it has been added.
        int changed = jdbc.update("""
                UPDATE monthly_expenses SET status = 'TRANSMIS', review_note = NULL,
                    original_name = COALESCE(original_name, ?), original_content = COALESCE(original_content, ?)
                WHERE company_id = ? AND id = ? AND status <> 'VALIDE'
                    AND (status = 'A_COMPLETER' OR original_name IS NULL)
                    AND (CAST(? AS VARCHAR) IS NULL OR original_name IS NULL)
                """, original == null ? null : original.name(), original == null ? null : original.content(),
                companyId, id, original == null ? null : original.name());
        requireChange(changed);
        event(id, user, "COMPLETE", note);
    }

    @Transactional
    public void review(User user, long companyId, long id, String status, String note,
                       BigDecimal deductibleVat, Integer revision) {
        if (requireAccess(user, companyId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (!"VALIDE".equals(status) && !("A_COMPLETER".equals(status) && note != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indiquez la précision attendue.");
        }
        if (deductibleVat != null && (!"VALIDE".equals(status) || !validVatAmount(deductibleVat))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vérifiez le montant de TVA déductible.");
        }
        deductibleVat = money(deductibleVat);
        int changed = jdbc.update("""
                UPDATE monthly_expenses SET status = ?, review_note = ?, deductible_vat = ?
                WHERE company_id = ? AND id = ?
                    AND (status = 'TRANSMIS' OR (status = 'VALIDE' AND ? = 'VALIDE'
                        AND deductible_vat IS NULL AND CAST(? AS NUMERIC(15, 2)) IS NOT NULL))
                    AND vat_revision = ?
                    AND (? <> 'VALIDE' OR original_name IS NOT NULL)
                    AND (CAST(? AS NUMERIC(15, 2)) IS NULL
                         OR (document_kind IN ('ACHAT', 'AVOIR_ACHAT') AND ? <= vat_amount))
                """, status, note, deductibleVat, companyId, id, status, deductibleVat, revision == null ? 0 : revision, status,
                deductibleVat, deductibleVat);
        requireChange(changed);
        event(id, user, status, note);
        if (deductibleVat != null) {
            event(id, user, "DEDUCTION_CONFIRMEE", deductibleVat.toPlainString() + " EUR");
        }
    }

    public Original original(User user, long companyId, long id) {
        requireAccess(user, companyId);
        return original(companyId, id);
    }

    public List<Event> history(User user, long companyId, long id) {
        requireAccess(user, companyId);
        return history(companyId, id);
    }

    private List<Event> history(long companyId, long id) {
        return jdbc.query("""
                SELECT event_type, note, event_time FROM monthly_expense_events
                JOIN monthly_expenses ON monthly_expenses.id = expense_id
                WHERE company_id = ? AND expense_id = ? ORDER BY monthly_expense_events.id
                """, (row, index) -> new Event(row.getString(1), row.getString(2),
                row.getObject(3, OffsetDateTime.class)), companyId, id);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public void export(User user, long companyId, YearMonth month, OutputStream output) throws IOException {
        requireAccess(user, companyId);
        List<Expense> expenses = list(companyId, month);
        StringBuilder index = new StringBuilder("id;date;description;montant_eur;statut;justificatif;type;htva_eur;tva_eur;tva_deductible_confirmee_eur\r\n");
        StringBuilder history = new StringBuilder("depense_id;horodatage;evenement;note\r\n");
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            for (Expense expense : expenses) {
                String path = "";
                if (expense.originalName() != null) {
                    Original original = original(companyId, expense.id());
                    path = "justificatifs/" + expense.id() + "-" + original.name();
                    write(zip, path, original.content());
                }
                index.append(expense.id()).append(';').append(expense.date()).append(';')
                        .append(csv(expense.description())).append(';').append(expense.amount().toPlainString())
                        .append(';').append(expense.status()).append(';').append(csv(path)).append(';')
                        .append(expense.kind()).append(';').append(csvAmount(expense.vatBase())).append(';')
                        .append(csvAmount(expense.vatAmount())).append(';').append(csvAmount(expense.deductibleVat()))
                        .append("\r\n");
                for (Event event : history(companyId, expense.id())) {
                    history.append(expense.id()).append(';').append(event.time()).append(';')
                            .append(event.type()).append(';').append(csv(event.note() == null ? "" : event.note()))
                            .append("\r\n");
                }
            }
            write(zip, "index.csv", index.toString().getBytes(StandardCharsets.UTF_8));
            write(zip, "historique.csv", history.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    private List<Expense> list(long companyId, YearMonth month) {
        return list(companyId, month.atDay(1), month.plusMonths(1).atDay(1));
    }

    private List<Expense> list(long companyId, LocalDate start, LocalDate endExclusive) {
        return jdbc.query("SELECT " + COLUMNS + " FROM monthly_expenses "
                        + "WHERE company_id = ? AND expense_date >= ? AND expense_date < ? ORDER BY expense_date, id",
                EXPENSE, companyId, start, endExclusive);
    }

    private static boolean validVatAmount(BigDecimal amount) {
        return amount.signum() >= 0 && amount.stripTrailingZeros().scale() <= 2
                && amount.compareTo(new BigDecimal("10000000000000")) < 0;
    }

    private static boolean sameAmount(BigDecimal first, BigDecimal second) {
        return first == null ? second == null : second != null && first.compareTo(second) == 0;
    }

    private static BigDecimal money(BigDecimal amount) {
        return amount == null ? null : amount.setScale(2);
    }

    private static String csvAmount(BigDecimal amount) {
        return amount == null ? "" : amount.toPlainString();
    }

    private Original original(long companyId, long id) {
        return jdbc.query("""
                SELECT original_name, original_content FROM monthly_expenses
                WHERE company_id = ? AND id = ? AND original_name IS NOT NULL
                """, (row, index) -> new Original(row.getString(1), row.getBytes(2)), companyId, id)
                .stream().findFirst().orElseThrow(MonthlyExpenseService::notFound);
    }

    private void event(long id, User user, String type, String note) {
        jdbc.update("INSERT INTO monthly_expense_events(expense_id, actor_id, event_type, note) VALUES (?, ?, ?, ?)",
                id, user.getId(), type, note);
    }

    private void requireOwner(User user, long companyId) {
        if (!requireAccess(user, companyId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    private static void requireChange(int changed) {
        if (changed == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "L'opération est indisponible pour cette dépense.");
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private static void write(ZipOutputStream zip, String path, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static String csv(String value) {
        String stripped = value.stripLeading();
        if (!stripped.isEmpty() && "=+-@".indexOf(stripped.charAt(0)) >= 0) {
            value = "'" + value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
