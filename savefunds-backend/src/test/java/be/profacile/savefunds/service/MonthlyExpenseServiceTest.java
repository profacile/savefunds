package be.profacile.savefunds.service;

import be.profacile.savefunds.domain.entity.AccountantClientAccess;
import be.profacile.savefunds.domain.entity.Company;
import be.profacile.savefunds.domain.entity.User;
import be.profacile.savefunds.domain.enums.AccountantClientAccessStatus;
import be.profacile.savefunds.domain.enums.Role;
import be.profacile.savefunds.domain.repository.AccountantClientAccessRepository;
import be.profacile.savefunds.domain.repository.CompanyRepository;
import be.profacile.savefunds.domain.service.MonthlyExpenseService;
import be.profacile.savefunds.domain.service.MonthlyExpenseService.DocumentKind;
import be.profacile.savefunds.domain.service.MonthlyExpenseService.Original;
import be.profacile.savefunds.domain.service.MonthlyExpenseService.VatDetails;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class MonthlyExpenseServiceTest {
    @Test
    void completesAndExportsADossierOnlyForAuthorizedUsers() throws Exception {
        var source = new DriverManagerDataSource(
                "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE entreprises (id BIGINT PRIMARY KEY)");
        jdbc.update("INSERT INTO entreprises (id) VALUES (10)");
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V17__monthly_expenses.sql"),
                new ClassPathResource("db/migration/V18__monthly_expense_vat.sql")).execute(source);
        var companies = mock(CompanyRepository.class, withSettings().mockMaker(MockMakers.PROXY));
        var accesses = mock(AccountantClientAccessRepository.class, withSettings().mockMaker(MockMakers.PROXY));
        var company = new Company();
        company.setUserId(1L);
        when(companies.findById(10L)).thenReturn(Optional.of(company));
        var owner = new User();
        owner.setId(1L);
        var accountant = new User();
        accountant.setId(2L);
        accountant.setRole(Role.COMPTABLE);
        var access = new AccountantClientAccess();
        access.setStatus(AccountantClientAccessStatus.ACTIVE);
        when(accesses.findByAccountantIdAndCompanyId(2L, 10L)).thenReturn(Optional.of(access));
        var service = new MonthlyExpenseService(jdbc, companies, accesses);
        var date = LocalDate.of(2026, 11, 5);
        var period = YearMonth.from(date);

        service.add(owner, 10L, date, "=Facture", new BigDecimal("24.20"), null,
                new VatDetails(DocumentKind.ACHAT, null, null));
        var expense = service.list(accountant, 10L, period).getFirst();
        long id = expense.id();
        assertThat(expense.originalName()).isNull();
        assertThatThrownBy(() -> service.review(accountant, 10L, id, "VALIDE", null, null, 0))
                .isInstanceOf(ResponseStatusException.class);
        service.review(accountant, 10L, id, "A_COMPLETER", "Merci de joindre l’original", null, 0);
        byte[] xml = "<Invoice/>".getBytes(StandardCharsets.UTF_8);
        service.complete(owner, 10L, id, "Original ajouté", new Original("facture.xml", xml));
        service.review(accountant, 10L, id, "VALIDE", null, null, 0);

        assertThat(service.history(owner, 10L, id)).hasSize(4);
        assertThat(service.list(owner, 10L, period.plusMonths(1))).isEmpty();
        var archive = new ByteArrayOutputStream();
        service.export(owner, 10L, period, archive);
        var entries = new HashMap<String, byte[]>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(archive.toByteArray()))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                entries.put(entry.getName(), zip.readAllBytes());
            }
        }
        assertThat(entries.get("justificatifs/" + id + "-facture.xml")).isEqualTo(xml);
        assertThat(new String(entries.get("index.csv"), StandardCharsets.UTF_8)).contains("'=Facture", "VALIDE");
        assertThat(new String(entries.get("historique.csv"), StandardCharsets.UTF_8)).contains("Original ajouté");

        assertThat(service.vatSummary(owner, 10L, period, false).missingAmounts()).isEqualTo(1);
        var tax = new VatDetails(DocumentKind.ACHAT, new BigDecimal("20.00"), new BigDecimal("4.20"));
        service.updateVat(owner, 10L, id, tax, 0);
        assertThatThrownBy(() -> service.review(accountant, 10L, id, "VALIDE", null, BigDecimal.ONE, 0))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.review(accountant, 10L, id, "VALIDE", null, new BigDecimal("5.00"), 1))
                .isInstanceOf(ResponseStatusException.class);
        service.review(accountant, 10L, id, "VALIDE", null, null, 1);
        service.review(accountant, 10L, id, "VALIDE", null, new BigDecimal("2.50"), 1);
        service.updateVat(owner, 10L, id, tax, 1);
        service.add(owner, 10L, date.minusMonths(1), "Vente", new BigDecimal("121.00"), null,
                new VatDetails(DocumentKind.VENTE, new BigDecimal("100.00"), new BigDecimal("21.00")));
        service.add(owner, 10L, date.plusMonths(1), "Avoir", new BigDecimal("12.10"), null,
                new VatDetails(DocumentKind.AVOIR_VENTE, new BigDecimal("10.00"), new BigDecimal("2.10")));
        service.add(owner, 10L, date.plusMonths(2), "Hors trimestre", new BigDecimal("121.00"), null,
                new VatDetails(DocumentKind.VENTE, new BigDecimal("100.00"), new BigDecimal("21.00")));
        var quarter = service.vatSummary(accountant, 10L, period, true);
        assertThat(quarter.documents()).hasSize(3);
        assertThat(quarter.start()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(quarter.end()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(quarter.sales().base()).isEqualByComparingTo("90.00");
        assertThat(quarter.sales().invoicedVat()).isEqualByComparingTo("18.90");
        assertThat(quarter.purchases().confirmedDeduction()).isEqualByComparingTo("2.50");
        assertThat(service.vatSummary(owner, 10L, period, false).sales().base()).isZero();
        assertThat(quarter.missingOriginals()).isEqualTo(2);
        service.updateVat(owner, 10L, id,
                new VatDetails(DocumentKind.ACHAT, new BigDecimal("22.20"), new BigDecimal("2.00")), 1);
        assertThat(service.vatSummary(accountant, 10L, period, false).deductionToReview()).isEqualTo(1);

        access.setStatus(AccountantClientAccessStatus.REVOKED);
        assertThatThrownBy(() -> service.original(accountant, 10L, id)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.vatSummary(accountant, 10L, period, true)).isInstanceOf(ResponseStatusException.class);
    }
}
