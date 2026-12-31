package com.fecos.reports;

import com.fecos.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports/billing")
@RequiredArgsConstructor
public class BillingReportController {

    private final BillingReportService service;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','ACCOUNT_REP')")
    public ResponseEntity<ApiResponse<List<BillingReportService.BillingRow>>> rows(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID clientId) {
        return ResponseEntity.ok(ApiResponse.ok(service.rows(from, to, clientId)));
    }

    @GetMapping("/export")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','ACCOUNT_REP')")
    public ResponseEntity<byte[]> export(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID clientId,
            @RequestParam(defaultValue = "excel") String format) {
        boolean pdf = "pdf".equalsIgnoreCase(format);
        byte[] bytes = pdf ? service.pdf(from, to, clientId) : service.excel(from, to, clientId);
        var headers = new HttpHeaders();
        headers.setContentType(pdf ? MediaType.APPLICATION_PDF
                : MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        headers.setContentDispositionFormData("attachment", "billing-report." + (pdf ? "pdf" : "xlsx"));
        return ResponseEntity.ok().headers(headers).body(bytes);
    }
}
