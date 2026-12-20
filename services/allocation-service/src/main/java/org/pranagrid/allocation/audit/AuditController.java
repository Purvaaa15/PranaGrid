package org.pranagrid.allocation.audit;

import org.pranagrid.allocation.common.ApiResponse;
import org.pranagrid.allocation.common.PageResponse;
import org.pranagrid.allocation.security.AuthUser;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping("/events")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<PageResponse<AuditDtos.AuditEventResponse>>> listEvents(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        var result = auditService.listEvents(PageRequest.of(page, Math.min(size, 100)))
                .map(AuditDtos.AuditEventResponse::from);
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.from(result)));
    }

    @GetMapping("/events/{entityType}/{entityId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','COMPLIANCE_AUDITOR','TRANSPLANT_SURGEON')")
    public ResponseEntity<ApiResponse<PageResponse<AuditDtos.AuditEventResponse>>> listByEntity(
            @PathVariable String entityType,
            @PathVariable String entityId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        var result = auditService.listByEntity(entityType, entityId, PageRequest.of(page, Math.min(size, 100)))
                .map(AuditDtos.AuditEventResponse::from);
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.from(result)));
    }

    @GetMapping("/verify")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<AuditDtos.ChainVerificationResult>> verifyChain() {
        return ResponseEntity.ok(ApiResponse.ok(auditService.verifyChain()));
    }

    @PostMapping("/checkpoints")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<AuditDtos.CheckpointResponse>> createCheckpoint(
            @AuthenticationPrincipal AuthUser actor) {
        AuditCheckpoint cp = auditService.createCheckpoint(actor);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(AuditDtos.CheckpointResponse.from(cp)));
    }

    @GetMapping("/checkpoints")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<List<AuditDtos.CheckpointResponse>>> listCheckpoints() {
        var list = auditService.listCheckpoints().stream().map(AuditDtos.CheckpointResponse::from).toList();
        return ResponseEntity.ok(ApiResponse.ok(list));
    }

    @GetMapping("/checkpoints/{checkpointId}/verify")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<AuditDtos.CheckpointVerificationResult>> verifyCheckpoint(
            @PathVariable UUID checkpointId) {
        return ResponseEntity.ok(ApiResponse.ok(auditService.verifyCheckpoint(checkpointId)));
    }
}
