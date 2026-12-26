package com.expenseassistant.ledger;

import com.expenseassistant.category.EntryType;
import com.expenseassistant.user.CurrentUser;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The ledger as a file for Excel (UC-10). */
@RestController
public class LedgerExportController {

    /** Tells Excel that the file is UTF-8. */
    private static final String BYTE_ORDER_MARK = "\uFEFF";

    private final LedgerEntryRepository entryRepository;
    private final CurrentUser currentUser;

    public LedgerExportController(LedgerEntryRepository entryRepository, CurrentUser currentUser) {
        this.entryRepository = entryRepository;
        this.currentUser = currentUser;
    }

    @GetMapping("/api/entries/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        List<LedgerEntry> entries = entryRepository.findAll(
                new EntryFilter(from, to, null, null).forUser(currentUser.id()), Sort.by("entryDate", "id"));
        StringBuilder csv = new StringBuilder(BYTE_ORDER_MARK).append("Ngày,Loại,Danh mục,Mô tả,Số tiền\r\n");
        for (LedgerEntry entry : entries) {
            csv.append(entry.getEntryDate()).append(',')
                    .append(entry.getType() == EntryType.EXPENSE ? "Chi" : "Thu").append(',')
                    .append(cell(entry.getCategory().getName())).append(',')
                    .append(cell(entry.getDescription())).append(',')
                    .append(entry.getAmount()).append("\r\n");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("so-chi-tieu.csv").build().toString())
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    static String cell(String text) {
        // Excel would run a text that starts like this as a formula
        String safe = !text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0 ? "'" + text : text;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
