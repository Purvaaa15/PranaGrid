package org.pranagrid.allocation.hospital;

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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/hospitals")
public class HospitalController {

    private final HospitalService hospitalService;

    public HospitalController(HospitalService hospitalService) {
        this.hospitalService = hospitalService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR')")
    public ResponseEntity<ApiResponse<HospitalDtos.HospitalResponse>> register(
            @Valid @RequestBody HospitalDtos.CreateHospitalRequest request,
            @AuthenticationPrincipal AuthUser actor) {
        Hospital created = hospitalService.register(request, actor);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(HospitalDtos.HospitalResponse.from(created)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<HospitalDtos.HospitalResponse>>> list(
            @RequestParam(required = false) HospitalStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var result = hospitalService.list(status, PageRequest.of(page, Math.min(size, 100)))
                .map(HospitalDtos.HospitalResponse::from);
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.from(result)));
    }

    @GetMapping("/{hospitalId}")
    public ResponseEntity<ApiResponse<HospitalDtos.HospitalResponse>> getById(@PathVariable UUID hospitalId) {
        return ResponseEntity.ok(ApiResponse.ok(HospitalDtos.HospitalResponse.from(hospitalService.getById(hospitalId))));
    }

    @PostMapping("/{hospitalId}/verify")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<HospitalDtos.HospitalResponse>> verify(
            @PathVariable UUID hospitalId,
            @AuthenticationPrincipal AuthUser actor) {
        return ResponseEntity.ok(ApiResponse.ok(HospitalDtos.HospitalResponse.from(hospitalService.verify(hospitalId, actor))));
    }

    @PostMapping("/{hospitalId}/activate")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<HospitalDtos.HospitalResponse>> activate(
            @PathVariable UUID hospitalId,
            @AuthenticationPrincipal AuthUser actor) {
        return ResponseEntity.ok(ApiResponse.ok(HospitalDtos.HospitalResponse.from(hospitalService.activate(hospitalId, actor))));
    }

    @PostMapping("/{hospitalId}/suspend")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<HospitalDtos.HospitalResponse>> suspend(
            @PathVariable UUID hospitalId,
            @AuthenticationPrincipal AuthUser actor) {
        return ResponseEntity.ok(ApiResponse.ok(HospitalDtos.HospitalResponse.from(hospitalService.suspend(hospitalId, actor))));
    }
}
