package org.pranagrid.allocation.bulkimport;

import org.pranagrid.allocation.common.ApiResponse;
import org.pranagrid.allocation.security.AuthUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/imports")
public class BulkImportController {

    private final BulkImportService bulkImportService;

    public BulkImportController(BulkImportService bulkImportService) {
        this.bulkImportService = bulkImportService;
    }

    @PostMapping(value = "/hospitals", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<BulkImportDtos.ImportJobResponse>> importHospitals(
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal AuthUser actor) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(bulkImportService.importHospitals(file, actor)));
    }

    @PostMapping(value = "/donor-organs", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR')")
    public ResponseEntity<ApiResponse<BulkImportDtos.ImportJobResponse>> importDonorOrgans(
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal AuthUser actor) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(bulkImportService.importDonorOrgans(file, actor)));
    }

    @GetMapping("/jobs")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<List<BulkImportDtos.ImportJobResponse>>> listJobs() {
        return ResponseEntity.ok(ApiResponse.ok(bulkImportService.listJobs()));
    }

    @GetMapping("/jobs/{jobId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_COORDINATOR','COMPLIANCE_AUDITOR')")
    public ResponseEntity<ApiResponse<BulkImportDtos.ImportJobResponse>> getJob(@PathVariable UUID jobId) {
        return ResponseEntity.ok(ApiResponse.ok(bulkImportService.getJob(jobId)));
    }
}
