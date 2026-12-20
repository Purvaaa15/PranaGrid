package org.pranagrid.allocation.recipient;

import jakarta.validation.Valid;
import org.pranagrid.allocation.common.ApiResponse;
import org.pranagrid.allocation.common.PageResponse;
import org.pranagrid.allocation.security.AuthUser;
import org.springframework.data.domain.PageRequest;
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
@RequestMapping("/api/v1/recipients")
public class RecipientController {

    private final RecipientService recipientService;

    public RecipientController(RecipientService recipientService) {
        this.recipientService = recipientService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR')")
    public ResponseEntity<ApiResponse<RecipientDtos.RecipientResponse>> register(
            @Valid @RequestBody RecipientDtos.CreateRecipientRequest request,
            @AuthenticationPrincipal AuthUser actor) {
        Recipient created = recipientService.register(request, actor);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(RecipientDtos.RecipientResponse.from(created)));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','TRANSPLANT_SURGEON','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<PageResponse<RecipientDtos.RecipientResponse>>> list(
            @RequestParam(required = false) UUID hospitalId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal AuthUser actor) {
        var result = recipientService.list(actor, hospitalId, PageRequest.of(page, Math.min(size, 100)))
                .map(RecipientDtos.RecipientResponse::from);
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.from(result)));
    }

    @GetMapping("/{recipientId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','TRANSPLANT_SURGEON','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<RecipientDtos.RecipientResponse>> getById(@PathVariable UUID recipientId) {
        return ResponseEntity.ok(ApiResponse.ok(RecipientDtos.RecipientResponse.from(recipientService.getById(recipientId))));
    }

    @PatchMapping("/{recipientId}/eligibility")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','TRANSPLANT_SURGEON')")
    public ResponseEntity<ApiResponse<RecipientDtos.RecipientResponse>> updateEligibility(
            @PathVariable UUID recipientId,
            @Valid @RequestBody RecipientDtos.UpdateEligibilityRequest request,
            @AuthenticationPrincipal AuthUser actor) {
        return ResponseEntity.ok(ApiResponse.ok(
                RecipientDtos.RecipientResponse.from(recipientService.updateEligibility(recipientId, request, actor))));
    }
}
