package org.pranagrid.allocation.allocation;

import jakarta.validation.Valid;
import org.pranagrid.allocation.common.ApiResponse;
import org.pranagrid.allocation.common.PageResponse;
import org.pranagrid.allocation.security.AuthUser;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/allocations")
public class AllocationController {

    private final AllocationService allocationService;

    public AllocationController(AllocationService allocationService) {
        this.allocationService = allocationService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','TRANSPLANT_SURGEON')")
    public ResponseEntity<ApiResponse<AllocationDtos.AllocationResponse>> propose(
            @Valid @RequestBody AllocationDtos.ProposeAllocationRequest request,
            @AuthenticationPrincipal AuthUser actor) {
        Allocation created = allocationService.propose(request, actor);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(AllocationDtos.AllocationResponse.from(created),
                        "Allocation created in PENDING_APPROVAL state; human authorization required."));
    }

    @PostMapping("/{allocationId}/approve")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','TRANSPLANT_SURGEON')")
    public ResponseEntity<ApiResponse<AllocationDtos.AllocationResponse>> approve(
            @PathVariable UUID allocationId,
            @Valid @RequestBody AllocationDtos.DecisionRequest request,
            @AuthenticationPrincipal AuthUser actor) {
        return ResponseEntity.ok(ApiResponse.ok(
                AllocationDtos.AllocationResponse.from(allocationService.approve(allocationId, request, actor))));
    }

    @PostMapping("/{allocationId}/reject")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','TRANSPLANT_SURGEON')")
    public ResponseEntity<ApiResponse<AllocationDtos.AllocationResponse>> reject(
            @PathVariable UUID allocationId,
            @Valid @RequestBody AllocationDtos.DecisionRequest request,
            @AuthenticationPrincipal AuthUser actor) {
        return ResponseEntity.ok(ApiResponse.ok(
                AllocationDtos.AllocationResponse.from(allocationService.reject(allocationId, request, actor))));
    }

    @GetMapping("/{allocationId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','TRANSPLANT_SURGEON','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<AllocationDtos.AllocationResponse>> getById(@PathVariable UUID allocationId) {
        return ResponseEntity.ok(ApiResponse.ok(AllocationDtos.AllocationResponse.from(allocationService.getById(allocationId))));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','TRANSPLANT_SURGEON','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<PageResponse<AllocationDtos.AllocationResponse>>> list(
            @RequestParam(required = false) AllocationStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(page, Math.min(size, 100), Sort.by("proposedAt").descending());
        var result = allocationService.list(status, pageable).map(AllocationDtos.AllocationResponse::from);
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.from(result)));
    }
}
