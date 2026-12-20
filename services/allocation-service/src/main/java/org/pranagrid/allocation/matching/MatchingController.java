package org.pranagrid.allocation.matching;

import jakarta.validation.Valid;
import org.pranagrid.allocation.common.ApiResponse;
import org.pranagrid.allocation.security.AuthUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/matching")
public class MatchingController {

    private final MatchingService matchingService;

    public MatchingController(MatchingService matchingService) {
        this.matchingService = matchingService;
    }

    @PostMapping("/run")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','TRANSPLANT_SURGEON')")
    public ResponseEntity<ApiResponse<MatchingDtos.MatchingRunResponse>> run(
            @Valid @RequestBody MatchingDtos.RunMatchingRequest request,
            @AuthenticationPrincipal AuthUser actor) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(matchingService.execute(request, actor)));
    }

    @GetMapping("/runs/{runId}/reproduce")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','COMPLIANCE_AUDITOR','TRANSPLANT_SURGEON')")
    public ResponseEntity<ApiResponse<MatchingDtos.ReproductionVerificationResponse>> reproduce(
            @PathVariable UUID runId) {
        return ResponseEntity.ok(ApiResponse.ok(matchingService.reproduceRun(runId)));
    }

    @GetMapping("/fairness-summary")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<MatchingDtos.FairnessSummaryResponse>> fairnessSummary() {
        return ResponseEntity.ok(ApiResponse.ok(matchingService.fairnessSummary()));
    }

    @GetMapping("/policies")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','TRANSPLANT_SURGEON','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<List<MatchingPolicy>>> listPolicies() {
        return ResponseEntity.ok(ApiResponse.ok(matchingService.listPolicies()));
    }

    @PostMapping("/policies")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<MatchingPolicy>> createPolicy(
            @Valid @RequestBody MatchingDtos.CreatePolicyRequest request,
            @AuthenticationPrincipal AuthUser actor) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(matchingService.createPolicy(request, actor)));
    }
}
