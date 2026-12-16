package be.profacile.savefunds.api.controller;

import be.profacile.savefunds.domain.service.MonthlyExpenseService;
import be.profacile.savefunds.domain.service.MonthlyExpenseService.DocumentKind;
import be.profacile.savefunds.domain.service.MonthlyExpenseService.Event;
import be.profacile.savefunds.domain.service.MonthlyExpenseService.Expense;
import be.profacile.savefunds.domain.service.MonthlyExpenseService.Original;
import be.profacile.savefunds.domain.service.MonthlyExpenseService.VatDetails;
import be.profacile.savefunds.domain.service.MonthlyExpenseService.VatSummary;
import be.profacile.savefunds.security.service.CurrentUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/companies/{companyId}/monthly-expenses")
@RequiredArgsConstructor
public class MonthlyExpenseController {
    private static final Set<String> EXTENSIONS = Set.of("pdf", "jpg", "jpeg", "png", "xml", "ubl");
    private final MonthlyExpenseService expenses;
    private final CurrentUserService currentUser;

    public record Review(String status, @Size(max = 1000) String note, BigDecimal deductibleVat, Integer vatRevision) {}

    public record VatUpdate(DocumentKind kind, BigDecimal base, BigDecimal vat, @NotNull Integer revision) {}

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatus(ResponseStatusException exception) {
        String message = exception.getReason() == null ? "Dossier indisponible." : exception.getReason();
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message", message));
    }

    @ExceptionHandler({ServletRequestBindingException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Map<String, String>> handleInvalidInput() {
        return ResponseEntity.badRequest().body(Map.of("message", "Vérifiez les données saisies."));
    }

    @GetMapping
    public List<Expense> list(@PathVariable long companyId, @RequestParam String month) {
        return expenses.list(currentUser.getCurrentUser(), companyId, parseMonth(month));
    }

    @GetMapping("/vat-summary")
    public VatSummary vatSummary(@PathVariable long companyId, @RequestParam String month,
                                 @RequestParam(defaultValue = "false") boolean quarter) {
        return expenses.vatSummary(currentUser.getCurrentUser(), companyId, parseMonth(month), quarter);
    }

    @PutMapping("/{id}/vat")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateVat(@PathVariable long companyId, @PathVariable long id, @Valid @RequestBody VatUpdate data) {
        expenses.updateVat(currentUser.getCurrentUser(), companyId, id,
                new VatDetails(data.kind(), data.base(), data.vat()), data.revision());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public void add(@PathVariable long companyId,
                    @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                    @RequestParam String description,
                    @RequestParam BigDecimal amount, @RequestParam(required = false) MultipartFile file,
                    @RequestParam(defaultValue = "ACHAT") DocumentKind kind,
                    @RequestParam(required = false) BigDecimal vatBase,
                    @RequestParam(required = false) BigDecimal vatAmount) throws IOException {
        if (description.isBlank() || description.strip().length() > 200 || amount.signum() <= 0
                || amount.stripTrailingZeros().scale() > 2 || amount.compareTo(new BigDecimal("10000000000000")) >= 0
                || date.getYear() < 1900 || date.getYear() > 9998) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vérifiez la date, la description et le montant.");
        }
        expenses.add(currentUser.getCurrentUser(), companyId, date, description.strip(), amount, original(file),
                new VatDetails(kind, vatBase, vatAmount));
    }

    @PostMapping(path = "/{id}/complete", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void complete(@PathVariable long companyId, @PathVariable long id,
                         @RequestParam(required = false) String note,
                         @RequestParam(required = false) MultipartFile file) throws IOException {
        if (note != null && note.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La réponse est trop longue.");
        }
        expenses.complete(currentUser.getCurrentUser(), companyId, id, note(note), original(file));
    }

    @PutMapping("/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void review(@PathVariable long companyId, @PathVariable long id, @Valid @RequestBody Review review) {
        expenses.review(currentUser.getCurrentUser(), companyId, id, review.status(), note(review.note()),
                review.deductibleVat(), review.vatRevision());
    }

    @GetMapping("/{id}/history")
    public List<Event> history(@PathVariable long companyId, @PathVariable long id) {
        return expenses.history(currentUser.getCurrentUser(), companyId, id);
    }

    @GetMapping("/{id}/original")
    public ResponseEntity<byte[]> download(@PathVariable long companyId, @PathVariable long id) {
        Original original = expenses.original(currentUser.getCurrentUser(), companyId, id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment(original.name()))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(original.content());
    }

    @GetMapping("/export")
    public ResponseEntity<StreamingResponseBody> export(@PathVariable long companyId, @RequestParam String month) {
        YearMonth period = parseMonth(month);
        var user = currentUser.getCurrentUser();
        expenses.requireAccess(user, companyId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment("savefunds-" + period + ".zip"))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(output -> expenses.export(user, companyId, period, output));
    }

    private static Original original(MultipartFile file) throws IOException {
        if (file == null) {
            return null;
        }
        String name = file.getOriginalFilename();
        if (name == null || name.length() > 180 || file.isEmpty() || file.getSize() > 5 * 1024 * 1024
                || name.codePoints().anyMatch(c -> Character.isISOControl(c) || "/\\:*?\"<>|".indexOf(c) >= 0)
                || !name.contains(".") || !EXTENSIONS.contains(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Joignez un PDF, une image JPG/PNG ou un fichier XML/UBL de 5 Mo maximum.");
        }
        return new Original(name, file.getBytes());
    }

    private static YearMonth parseMonth(String value) {
        try {
            YearMonth month = YearMonth.parse(value);
            if (month.getYear() >= 1900 && month.getYear() <= 9998) {
                return month;
            }
        } catch (DateTimeParseException ignored) {
            // Return the same error for all unsupported periods.
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indiquez un mois au format AAAA-MM.");
    }

    private static String note(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String attachment(String name) {
        return ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build().toString();
    }
}
