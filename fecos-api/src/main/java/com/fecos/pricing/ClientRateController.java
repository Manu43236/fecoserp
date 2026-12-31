package com.fecos.pricing;

import com.fecos.common.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/client-rates")
@RequiredArgsConstructor
public class ClientRateController {

    private final ClientRateService service;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','ACCOUNT_REP','LAB_TECH')")
    public ResponseEntity<ApiResponse<Page<ClientProductRateResponse>>> list(
            @RequestParam(required = false) UUID clientId,
            @RequestParam(required = false) UUID productId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.ok(service.list(clientId, productId, page, size)));
    }

    @GetMapping("/client/{clientId}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','ACCOUNT_REP','LAB_TECH')")
    public ResponseEntity<ApiResponse<List<ClientProductRateResponse>>> forClient(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.ok(service.forClient(clientId)));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','ACCOUNT_REP')")
    public ResponseEntity<ApiResponse<ClientProductRateResponse>> create(
            @Valid @RequestBody ClientProductRateRequest req) {
        return ResponseEntity.ok(ApiResponse.ok(service.create(req)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','ACCOUNT_REP')")
    public ResponseEntity<ApiResponse<ClientProductRateResponse>> update(
            @PathVariable UUID id, @Valid @RequestBody ClientProductRateRequest req) {
        return ResponseEntity.ok(ApiResponse.ok(service.update(id, req)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','ACCOUNT_REP')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    /** Dry-run: classify the file, write nothing, surface conflicts for the user to resolve. */
    @PostMapping("/import/preview")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','ACCOUNT_REP')")
    public ResponseEntity<ApiResponse<ClientRateImportResult>> preview(
            @RequestParam("file") MultipartFile file) throws Exception {
        return ResponseEntity.ok(ApiResponse.ok(service.preview(file)));
    }

    /** Commit the import with the chosen resolution. */
    @PostMapping("/import/commit")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','ACCOUNT_REP')")
    public ResponseEntity<ApiResponse<ClientRateImportResult>> commit(
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "false") boolean overwriteConflicts,
            @RequestParam(defaultValue = "false") boolean includeZeroRate) throws Exception {
        return ResponseEntity.ok(ApiResponse.ok("Import complete",
                service.commit(file, overwriteConflicts, includeZeroRate)));
    }
}
