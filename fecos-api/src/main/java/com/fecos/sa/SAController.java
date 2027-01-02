package com.fecos.sa;

import com.fecos.auth.AuthResponse;
import com.fecos.auth.AuthService;
import com.fecos.auth.SignInLogRepository;
import com.fecos.auth.SignInLogResponse;
import com.fecos.common.ApiResponse;
import com.fecos.tenant.CreateTenantRequest;
import com.fecos.tenant.TenantEntity;
import com.fecos.tenant.TenantRepository;
import com.fecos.tenant.UpdateTenantRequest;
import com.fecos.tenant.TenantResponse;
import com.fecos.tenant.TenantService;
import com.fecos.upload.S3UploadService;
import com.fecos.users.SACreateUserRequest;
import com.fecos.users.SAUserResponse;
import com.fecos.users.UpdateUserRequest;
import com.fecos.users.UserRepository;
import com.fecos.users.UserResponse;
import com.fecos.users.UserService;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

@RestController
@RequestMapping("/api/v1/sa")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class SAController {

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final AuthService authService;
    private final UserRepository userRepository;
    private final UserService userService;
    private final S3UploadService s3;
    private final SignInLogRepository signInLogRepository;

    @GetMapping("/tenants")
    public ResponseEntity<ApiResponse<List<TenantResponse>>> listTenants() {
        return ResponseEntity.ok(ApiResponse.ok(tenantService.findAll()));
    }

    @PostMapping("/tenants")
    public ResponseEntity<ApiResponse<TenantResponse>> createTenant(@Valid @RequestBody CreateTenantRequest req) {
        return ResponseEntity.ok(ApiResponse.ok(tenantService.create(req)));
    }

    @PutMapping("/tenants/{id}")
    public ResponseEntity<ApiResponse<TenantResponse>> updateTenant(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTenantRequest req) {
        return ResponseEntity.ok(ApiResponse.ok(tenantService.update(id, req)));
    }

    // Super-Admin-only subscription control. Class-level @PreAuthorize('SUPER_ADMIN') gates it;
    // there is no tenant-facing equivalent, so tenant users can never change their own trial.
    @PutMapping("/tenants/{id}/subscription")
    public ResponseEntity<ApiResponse<TenantResponse>> updateSubscription(
            @PathVariable UUID id,
            @Valid @RequestBody com.fecos.tenant.UpdateSubscriptionRequest req) {
        return ResponseEntity.ok(ApiResponse.ok(tenantService.updateSubscription(id, req)));
    }

    @DeleteMapping("/tenants/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteTenant(@PathVariable UUID id) {
        tenantService.deactivate(id);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @GetMapping("/users")
    public ResponseEntity<ApiResponse<List<SAUserResponse>>> listUsers(
            @RequestParam(required = false) UUID tenantId) {
        Map<UUID, String> tenantNames = new HashMap<>();
        tenantRepository.findAllByIsDeletedFalseOrderByCompanyNameAsc()
                .forEach(t -> tenantNames.put(t.getId(), t.getCompanyName() != null ? t.getCompanyName() : "—"));

        Map<UUID, Instant> lastSignIns = new HashMap<>();
        signInLogRepository.findLastSignInPerUser()
                .forEach(row -> lastSignIns.put((UUID) row[0], (Instant) row[1]));

        List<SAUserResponse> users = (tenantId != null
                ? userRepository.findAllByTenantIdAndIsDeletedFalseOrderByCreatedAtDesc(tenantId)
                : userRepository.findAllByIsDeletedFalseOrderByCreatedAtDesc())
                .stream().map(u -> SAUserResponse.from(u, tenantNames, lastSignIns)).toList();
        return ResponseEntity.ok(ApiResponse.ok(users));
    }

    @PostMapping("/users")
    public ResponseEntity<ApiResponse<UserResponse>> createUser(@Valid @RequestBody SACreateUserRequest req) {
        return ResponseEntity.ok(ApiResponse.ok(userService.createForTenant(req)));
    }

    @PutMapping("/users/{id}")
    public ResponseEntity<ApiResponse<UserResponse>> updateUser(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateUserRequest req) {
        return ResponseEntity.ok(ApiResponse.ok(userService.updateById(id, req)));
    }

    @PostMapping("/users/{id}/reset-pin")
    public ResponseEntity<ApiResponse<Void>> resetUserPin(
            @PathVariable UUID id,
            @Valid @RequestBody com.fecos.users.ResetPinRequest req) {
        userService.resetPinById(id, req);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @PostMapping(value = "/tenants/{id}/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadTenantLogo(
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file) throws IOException {
        TenantEntity tenant = tenantRepository.findByIdAndIsDeletedFalse(id)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));
        String url = s3.upload(tenant.getCompanyName(), "tenant-logos", file);
        tenant.setLogoUrl(url);
        tenantRepository.save(tenant);
        return ResponseEntity.ok(ApiResponse.ok(Map.of("url", url)));
    }

    @PostMapping("/tenants/{id}/impersonate")
    public ResponseEntity<ApiResponse<AuthResponse>> impersonate(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(authService.impersonateToken(id)));
    }

    @GetMapping("/sign-in-logs")
    public ResponseEntity<ApiResponse<List<SignInLogResponse>>> signInLogs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        Map<UUID, String> tenantNames = new HashMap<>();
        tenantRepository.findAllByIsDeletedFalseOrderByCompanyNameAsc()
                .forEach(t -> tenantNames.put(t.getId(), t.getCompanyName() != null ? t.getCompanyName() : "—"));

        Map<UUID, com.fecos.users.UserEntity> userMap = new HashMap<>();
        userRepository.findAllByIsDeletedFalseOrderByCreatedAtDesc()
                .forEach(u -> userMap.put(u.getId(), u));

        Page<com.fecos.auth.SignInLogEntity> logs = signInLogRepository
                .findAllByOrderBySignedInAtDesc(PageRequest.of(page, size));

        List<SignInLogResponse> result = logs.stream().map(log -> {
            com.fecos.users.UserEntity u = userMap.get(log.getUserId());
            String name   = u != null ? u.getFullName()     : "Unknown";
            String mobile = u != null ? u.getMobileNumber() : "—";
            String tname  = tenantNames.getOrDefault(log.getTenantId(), "—");
            return new SignInLogResponse(
                    log.getUserId().toString(),
                    name,
                    mobile,
                    log.getTenantId() != null ? log.getTenantId().toString() : null,
                    tname,
                    log.getPlatform(),
                    log.getSignedInAt()
            );
        }).toList();

        return ResponseEntity.ok(ApiResponse.ok(result));
    }
}
