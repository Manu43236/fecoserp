package com.fecos.dashboard;

import com.fecos.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','ACCOUNT_REP','LAB_TECH')")
    public ResponseEntity<ApiResponse<DashboardResponse>> get() {
        return ResponseEntity.ok(ApiResponse.ok("Dashboard retrieved", dashboardService.get()));
    }

    @GetMapping("/my-clients")
    @PreAuthorize("hasRole('ACCOUNT_REP')")
    public ResponseEntity<ApiResponse<List<ClientHealthResponse>>> myClients() {
        return ResponseEntity.ok(ApiResponse.ok("Client health retrieved", dashboardService.getMyClients()));
    }
}
