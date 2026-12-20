package org.pranagrid.allocation.waitlist;

import jakarta.validation.Valid;
import org.pranagrid.allocation.common.ApiResponse;
import org.pranagrid.allocation.common.PageResponse;
import org.pranagrid.allocation.recipient.OrganType;
import org.pranagrid.allocation.security.AuthUser;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/waitlist")
public class WaitlistController {

    private final WaitlistService waitlistService;

    public WaitlistController(WaitlistService waitlistService) {
        this.waitlistService = waitlistService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR')")
    public ResponseEntity<ApiResponse<WaitlistDtos.WaitlistResponse>> add(
            @Valid @RequestBody WaitlistDtos.AddToWaitlistRequest request,
            @AuthenticationPrincipal AuthUser actor) {
        WaitlistEntry created = waitlistService.add(request, actor);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(WaitlistDtos.WaitlistResponse.from(created)));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','TRANSPLANT_SURGEON','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<PageResponse<WaitlistDtos.WaitlistResponse>>> list(
            @RequestParam(required = false) OrganType organType,
            @RequestParam(required = false) WaitlistStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(page, Math.min(size, 100), Sort.by("urgencyLevel").descending().and(Sort.by("listedAt").ascending()));
        var result = waitlistService.list(organType, status, pageable).map(WaitlistDtos.WaitlistResponse::from);
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.from(result)));
    }

    @PatchMapping("/{entryId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','TRANSPLANT_SURGEON')")
    public ResponseEntity<ApiResponse<WaitlistDtos.WaitlistResponse>> update(
            @PathVariable UUID entryId,
            @Valid @RequestBody WaitlistDtos.UpdateWaitlistRequest request,
            @AuthenticationPrincipal AuthUser actor) {
        return ResponseEntity.ok(ApiResponse.ok(WaitlistDtos.WaitlistResponse.from(waitlistService.update(entryId, request, actor))));
    }
}
