package org.pranagrid.allocation.donor;

import jakarta.validation.Valid;
import org.pranagrid.allocation.common.ApiResponse;
import org.pranagrid.allocation.common.PageResponse;
import org.pranagrid.allocation.recipient.OrganType;
import org.pranagrid.allocation.security.AuthUser;
import org.springframework.data.domain.PageRequest;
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
@RequestMapping("/api/v1/donor-organs")
public class DonorOrganController {

    private final DonorOrganService donorOrganService;

    public DonorOrganController(DonorOrganService donorOrganService) {
        this.donorOrganService = donorOrganService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR')")
    public ResponseEntity<ApiResponse<DonorOrganDtos.DonorOrganResponse>> register(
            @Valid @RequestBody DonorOrganDtos.CreateDonorOrganRequest request,
            @AuthenticationPrincipal AuthUser actor) {
        DonorOrgan created = donorOrganService.register(request, actor);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(DonorOrganDtos.DonorOrganResponse.from(created)));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','TRANSPLANT_SURGEON','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<PageResponse<DonorOrganDtos.DonorOrganResponse>>> list(
            @RequestParam(required = false) OrganType organType,
            @RequestParam(required = false) DonorOrganStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var result = donorOrganService.list(organType, status, PageRequest.of(page, Math.min(size, 100)))
                .map(DonorOrganDtos.DonorOrganResponse::from);
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.from(result)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','TRANSPLANT_SURGEON','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<DonorOrganDtos.DonorOrganResponse>> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(DonorOrganDtos.DonorOrganResponse.from(donorOrganService.getById(id))));
    }
}
