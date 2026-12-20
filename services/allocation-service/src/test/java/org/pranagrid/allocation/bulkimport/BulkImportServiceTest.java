package org.pranagrid.allocation.bulkimport;

import org.junit.jupiter.api.Test;
import org.pranagrid.allocation.common.DomainExceptions;
import org.pranagrid.allocation.donor.DonorOrganService;
import org.pranagrid.allocation.hospital.HospitalDtos;
import org.pranagrid.allocation.hospital.HospitalRepository;
import org.pranagrid.allocation.hospital.HospitalService;
import org.pranagrid.allocation.security.AuthUser;
import org.pranagrid.allocation.security.Role;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BulkImportServiceTest {

    @Test
    void handlesPartialSuccessWithDuplicatesAndValidationErrors() {
        HospitalService hospitalService = mock(HospitalService.class);
        HospitalRepository hospitalRepo = mock(HospitalRepository.class);
        DonorOrganService donorService = mock(DonorOrganService.class);
        ImportJobRepository jobRepo = mock(ImportJobRepository.class);
        ImportRowErrorRepository errRepo = mock(ImportRowErrorRepository.class);

        when(hospitalService.register(any(HospitalDtos.CreateHospitalRequest.class), any(AuthUser.class)))
                .thenReturn(null);
        when(jobRepo.save(any(ImportJob.class))).thenAnswer(inv -> inv.getArgument(0));

        BulkImportService service = new BulkImportService(hospitalService, hospitalRepo, donorService, jobRepo, errRepo);
        String csv = String.join("\n",
                "code,name,city,state,region_code,latitude,longitude,license_number,contact_email,transplant_capable",
                "H1,AIIMS Demo,New Delhi,DL,NORTH,28.5672,77.2100,LIC-1,h1@demo.local,true",
                "H1,Duplicate Row,New Delhi,DL,NORTH,28.5672,77.2100,LIC-2,h1b@demo.local,true",
                "H2,Bad Lat,Mumbai,MH,WEST,999.0,72.8777,LIC-3,h2@demo.local,true"
        );
        var file = new MockMultipartFile("file", "hospitals.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        AuthUser admin = new AuthUser(UUID.randomUUID(), "admin@pranagrid.local", Role.SUPER_ADMIN, null);

        var result = service.importHospitals(file, admin);

        assertEquals(ImportStatus.PARTIAL_SUCCESS, result.status());
        assertEquals(3, result.totalRows());
        assertEquals(1, result.succeededRows());
        assertEquals(1, result.duplicateRows());
        assertEquals(1, result.failedRows());
        assertEquals(2, result.errors().size());
        assertEquals("DUPLICATE_IN_FILE", result.errors().get(0).errorCode());
        assertEquals("VALIDATION_ERROR", result.errors().get(1).errorCode());
    }

    @Test
    void rejectsNonCsvFile() {
        BulkImportService service = new BulkImportService(
                mock(HospitalService.class), mock(HospitalRepository.class),
                mock(DonorOrganService.class), mock(ImportJobRepository.class), mock(ImportRowErrorRepository.class));
        var file = new MockMultipartFile("file", "hospitals.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));
        AuthUser admin = new AuthUser(UUID.randomUUID(), "admin@pranagrid.local", Role.SUPER_ADMIN, null);

        assertThrows(DomainExceptions.ValidationException.class, () -> service.importHospitals(file, admin));
    }

    @Test
    void stripsUtf8BomFromUploadedCsv() {
        HospitalService hospitalService = mock(HospitalService.class);
        ImportJobRepository jobRepo = mock(ImportJobRepository.class);
        when(hospitalService.register(any(HospitalDtos.CreateHospitalRequest.class), any(AuthUser.class))).thenReturn(null);
        when(jobRepo.save(any(ImportJob.class))).thenAnswer(inv -> inv.getArgument(0));

        BulkImportService service = new BulkImportService(
                hospitalService, mock(HospitalRepository.class),
                mock(DonorOrganService.class), jobRepo, mock(ImportRowErrorRepository.class));
        String bomCsv = "\uFEFFcode,name,city,state,region_code,latitude,longitude,license_number,contact_email,transplant_capable\n"
                + "HBOM,BOM Hospital,Delhi,DL,NORTH,28.5,77.2,LIC-BOM,bom@demo.local,true";
        var file = new MockMultipartFile("file", "bom.csv", "text/csv", bomCsv.getBytes(StandardCharsets.UTF_8));
        AuthUser admin = new AuthUser(UUID.randomUUID(), "admin@pranagrid.local", Role.SUPER_ADMIN, null);

        var result = service.importHospitals(file, admin);
        assertEquals(ImportStatus.COMPLETED, result.status());
        assertEquals(1, result.succeededRows());
    }
}
