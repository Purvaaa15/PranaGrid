package org.pranagrid.allocation.bulkimport;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.pranagrid.allocation.common.DomainExceptions;
import org.pranagrid.allocation.donor.DonorOrganDtos;
import org.pranagrid.allocation.donor.DonorOrganService;
import org.pranagrid.allocation.hospital.Hospital;
import org.pranagrid.allocation.hospital.HospitalDtos;
import org.pranagrid.allocation.hospital.HospitalRepository;
import org.pranagrid.allocation.hospital.HospitalService;
import org.pranagrid.allocation.recipient.BloodGroup;
import org.pranagrid.allocation.recipient.OrganType;
import org.pranagrid.allocation.security.AuthUser;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class BulkImportService {

    private static final int MAX_ROWS = 5000;

    private final HospitalService hospitalService;
    private final HospitalRepository hospitalRepository;
    private final DonorOrganService donorOrganService;
    private final ImportJobRepository importJobRepository;
    private final ImportRowErrorRepository errorRepository;

    public BulkImportService(HospitalService hospitalService,
                             HospitalRepository hospitalRepository,
                             DonorOrganService donorOrganService,
                             ImportJobRepository importJobRepository,
                             ImportRowErrorRepository errorRepository) {
        this.hospitalService = hospitalService;
        this.hospitalRepository = hospitalRepository;
        this.donorOrganService = donorOrganService;
        this.importJobRepository = importJobRepository;
        this.errorRepository = errorRepository;
    }

    public BulkImportDtos.ImportJobResponse importHospitals(MultipartFile file, AuthUser actor) {
        validateFile(file);
        Instant startedAt = Instant.now();
        UUID jobId = UUID.randomUUID();
        List<ImportRowError> errors = new ArrayList<>();
        Set<String> seenCodes = new HashSet<>();
        int total = 0;
        int succeeded = 0;
        int duplicates = 0;
        int failed = 0;

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setTrim(true)
                .setIgnoreEmptyLines(true)
                .build();

        try (BufferedReader reader = openCsvReader(file);
             CSVParser parser = format.parse(reader)) {
            requireHeaders(parser, List.of("code", "name", "city", "state", "region_code",
                    "latitude", "longitude", "license_number", "contact_email", "transplant_capable"));

            for (CSVRecord rec : parser) {
                total++;
                if (total > MAX_ROWS) {
                    throw new DomainExceptions.ValidationException("CSV exceeds maximum allowed rows (" + MAX_ROWS + ")");
                }
                int rowNum = (int) rec.getRecordNumber() + 1;
                try {
                    String code = required(rec, "code").toUpperCase();
                    if (!seenCodes.add(code)) {
                        duplicates++;
                        errors.add(new ImportRowError(UUID.randomUUID(), jobId, rowNum,
                                "DUPLICATE_IN_FILE", "Duplicate hospital code in CSV: " + code, rec.toString()));
                        continue;
                    }
                    double lat = Double.parseDouble(required(rec, "latitude"));
                    double lon = Double.parseDouble(required(rec, "longitude"));
                    boolean transplantCapable = Boolean.parseBoolean(required(rec, "transplant_capable"));
                    if (lat < -90 || lat > 90 || lon < -180 || lon > 180) {
                        throw new IllegalArgumentException("Coordinates out of valid lat/lon bounds");
                    }

                    var req = new HospitalDtos.CreateHospitalRequest(
                            code, required(rec, "name"), required(rec, "city"), required(rec, "state"),
                            required(rec, "region_code"), lat, lon, required(rec, "license_number"),
                            required(rec, "contact_email"), transplantCapable
                    );
                    hospitalService.register(req, actor);
                    succeeded++;
                } catch (DomainExceptions.ConflictException ce) {
                    duplicates++;
                    errors.add(new ImportRowError(UUID.randomUUID(), jobId, rowNum,
                            "DUPLICATE_IN_DB", ce.getMessage(), rec.toString()));
                } catch (Exception ex) {
                    failed++;
                    errors.add(new ImportRowError(UUID.randomUUID(), jobId, rowNum,
                            "VALIDATION_ERROR", ex.getMessage(), rec.toString()));
                }
            }
        } catch (IOException e) {
            throw new DomainExceptions.ValidationException("Unable to read CSV file: " + e.getMessage());
        }

        return finalizeJob(jobId, ImportType.HOSPITALS, safeFilename(file), total, succeeded, failed, duplicates, errors, actor, startedAt);
    }

    public BulkImportDtos.ImportJobResponse importDonorOrgans(MultipartFile file, AuthUser actor) {
        validateFile(file);
        Instant startedAt = Instant.now();
        UUID jobId = UUID.randomUUID();
        List<ImportRowError> errors = new ArrayList<>();
        Set<String> seenCodes = new HashSet<>();
        int total = 0;
        int succeeded = 0;
        int duplicates = 0;
        int failed = 0;

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setTrim(true)
                .setIgnoreEmptyLines(true)
                .build();

        try (BufferedReader reader = openCsvReader(file);
             CSVParser parser = format.parse(reader)) {
            requireHeaders(parser, List.of("donor_code", "hospital_code", "organ_type",
                    "blood_group", "hla_alleles", "retrieved_at"));

            for (CSVRecord rec : parser) {
                total++;
                if (total > MAX_ROWS) {
                    throw new DomainExceptions.ValidationException("CSV exceeds maximum allowed rows (" + MAX_ROWS + ")");
                }
                int rowNum = (int) rec.getRecordNumber() + 1;
                try {
                    String donorCode = required(rec, "donor_code").toUpperCase();
                    if (!seenCodes.add(donorCode)) {
                        duplicates++;
                        errors.add(new ImportRowError(UUID.randomUUID(), jobId, rowNum,
                                "DUPLICATE_IN_FILE", "Duplicate donor code in CSV: " + donorCode, rec.toString()));
                        continue;
                    }
                    String hospitalCode = required(rec, "hospital_code").toUpperCase();
                    Hospital hospital = hospitalRepository.findByCodeIgnoreCase(hospitalCode)
                            .orElseThrow(() -> new IllegalArgumentException("Unknown hospital_code: " + hospitalCode));
                    OrganType organ = OrganType.valueOf(required(rec, "organ_type").toUpperCase());
                    BloodGroup bg = BloodGroup.fromLabel(required(rec, "blood_group"));
                    String hlaRaw = rec.get("hla_alleles");
                    List<String> hla = (hlaRaw == null || hlaRaw.isBlank()) ? List.of()
                            : Arrays.stream(hlaRaw.split("[;|]")).map(String::trim).filter(s -> !s.isEmpty()).toList();
                    Instant retrievedAt = Instant.parse(required(rec, "retrieved_at"));
                    Instant deadline = (rec.isMapped("cold_ischemia_deadline") && !rec.get("cold_ischemia_deadline").isBlank())
                            ? Instant.parse(rec.get("cold_ischemia_deadline")) : null;

                    var req = new DonorOrganDtos.CreateDonorOrganRequest(
                            donorCode, hospital.getId(), organ, bg, hla, retrievedAt, deadline, true,
                            rec.isMapped("notes") ? rec.get("notes") : null
                    );
                    donorOrganService.register(req, actor);
                    succeeded++;
                } catch (DomainExceptions.ConflictException ce) {
                    duplicates++;
                    errors.add(new ImportRowError(UUID.randomUUID(), jobId, rowNum,
                            "DUPLICATE_IN_DB", ce.getMessage(), rec.toString()));
                } catch (Exception ex) {
                    failed++;
                    errors.add(new ImportRowError(UUID.randomUUID(), jobId, rowNum,
                            "VALIDATION_ERROR", ex.getMessage(), rec.toString()));
                }
            }
        } catch (IOException e) {
            throw new DomainExceptions.ValidationException("Unable to read CSV file: " + e.getMessage());
        }

        return finalizeJob(jobId, ImportType.DONOR_ORGANS, safeFilename(file), total, succeeded, failed, duplicates, errors, actor, startedAt);
    }

    public List<BulkImportDtos.ImportJobResponse> listJobs() {
        return importJobRepository.findAllByOrderByStartedAtDesc().stream()
                .map(j -> new BulkImportDtos.ImportJobResponse(
                        j.getId(), j.getImportType(), j.getFilename(), j.getStatus(),
                        j.getTotalRows(), j.getSucceededRows(), j.getFailedRows(), j.getDuplicateRows(),
                        j.getUploadedBy(), j.getStartedAt(), j.getCompletedAt(), List.of()))
                .toList();
    }

    public BulkImportDtos.ImportJobResponse getJob(UUID jobId) {
        ImportJob j = importJobRepository.findById(jobId)
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Import job not found: " + jobId));
        var errs = errorRepository.findByImportJobIdOrderByRowNumberAsc(jobId).stream()
                .map(BulkImportDtos.RowErrorResponse::from).toList();
        return new BulkImportDtos.ImportJobResponse(
                j.getId(), j.getImportType(), j.getFilename(), j.getStatus(),
                j.getTotalRows(), j.getSucceededRows(), j.getFailedRows(), j.getDuplicateRows(),
                j.getUploadedBy(), j.getStartedAt(), j.getCompletedAt(), errs);
    }

    private BulkImportDtos.ImportJobResponse finalizeJob(UUID jobId, ImportType type, String filename,
                                                         int total, int succeeded, int failed, int duplicates,
                                                         List<ImportRowError> errors, AuthUser actor, Instant startedAt) {
        ImportStatus status;
        if (total == 0 || (succeeded == 0 && (failed > 0 || duplicates > 0))) {
            status = ImportStatus.FAILED;
        } else if (failed > 0 || duplicates > 0) {
            status = ImportStatus.PARTIAL_SUCCESS;
        } else {
            status = ImportStatus.COMPLETED;
        }

        ImportJob job = new ImportJob(jobId, type, filename, status, total, succeeded, failed, duplicates,
                actor.userId(), startedAt, Instant.now());
        importJobRepository.save(job);
        if (!errors.isEmpty()) {
            errorRepository.saveAll(errors);
        }
        return new BulkImportDtos.ImportJobResponse(
                job.getId(), job.getImportType(), job.getFilename(), job.getStatus(),
                job.getTotalRows(), job.getSucceededRows(), job.getFailedRows(), job.getDuplicateRows(),
                job.getUploadedBy(), job.getStartedAt(), job.getCompletedAt(),
                errors.stream().map(BulkImportDtos.RowErrorResponse::from).toList()
        );
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new DomainExceptions.ValidationException("CSV file must not be empty");
        }
        String name = safeFilename(file).toLowerCase();
        if (!name.endsWith(".csv")) {
            throw new DomainExceptions.ValidationException("Only .csv files are accepted");
        }
    }

    private BufferedReader openCsvReader(MultipartFile file) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8));
        reader.mark(1);
        int first = reader.read();
        if (first != '\uFEFF' && first != -1) {
            reader.reset();
        }
        return reader;
    }

    private void requireHeaders(CSVParser parser, List<String> required) {
        Set<String> headers = parser.getHeaderMap().keySet();
        List<String> missing = required.stream().filter(h -> !headers.contains(h)).toList();
        if (!missing.isEmpty()) {
            throw new DomainExceptions.ValidationException("Missing required CSV header(s): " + String.join(", ", missing));
        }
    }

    private String required(CSVRecord rec, String column) {
        String val = rec.get(column);
        if (val == null || val.isBlank()) {
            throw new IllegalArgumentException("Missing required value for column '" + column + "'");
        }
        return val.trim();
    }

    private String safeFilename(MultipartFile file) {
        String raw = file.getOriginalFilename();
        if (raw == null || raw.isBlank()) {
            return "upload.csv";
        }
        return raw.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
