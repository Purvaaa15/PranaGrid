package org.pranagrid.allocation.matching;

import com.fasterxml.jackson.core.type.TypeReference;
import org.pranagrid.allocation.audit.AuditService;
import org.pranagrid.allocation.common.CanonicalJsonSerializer;
import org.pranagrid.allocation.common.DomainExceptions;
import org.pranagrid.allocation.donor.DonorOrgan;
import org.pranagrid.allocation.donor.DonorOrganService;
import org.pranagrid.allocation.hospital.Hospital;
import org.pranagrid.allocation.hospital.HospitalRepository;
import org.pranagrid.allocation.recipient.Recipient;
import org.pranagrid.allocation.recipient.RecipientRepository;
import org.pranagrid.allocation.security.AuthUser;
import org.pranagrid.allocation.waitlist.WaitlistEntry;
import org.pranagrid.allocation.waitlist.WaitlistRepository;
import org.pranagrid.allocation.waitlist.WaitlistStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class MatchingService {

    private final DonorOrganService donorOrganService;
    private final WaitlistRepository waitlistRepository;
    private final RecipientRepository recipientRepository;
    private final HospitalRepository hospitalRepository;
    private final MatchingPolicyRepository policyRepository;
    private final MatchingRunRepository matchingRunRepository;
    private final AuditService auditService;

    public MatchingService(DonorOrganService donorOrganService,
                           WaitlistRepository waitlistRepository,
                           RecipientRepository recipientRepository,
                           HospitalRepository hospitalRepository,
                           MatchingPolicyRepository policyRepository,
                           MatchingRunRepository matchingRunRepository,
                           AuditService auditService) {
        this.donorOrganService = donorOrganService;
        this.waitlistRepository = waitlistRepository;
        this.recipientRepository = recipientRepository;
        this.hospitalRepository = hospitalRepository;
        this.policyRepository = policyRepository;
        this.matchingRunRepository = matchingRunRepository;
        this.auditService = auditService;
    }

    @Transactional
    public MatchingDtos.MatchingRunResponse execute(MatchingDtos.RunMatchingRequest req, AuthUser actor) {
        DonorOrgan donor = donorOrganService.getById(req.donorOrganId());
        Hospital retrievalHospital = hospitalRepository.findById(donor.getRetrievalHospitalId())
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Retrieval hospital not found"));
        MatchingPolicy policy = resolvePolicy(donor.getOrganType().name(), req.policyCode(), req.policyVersion());
        MatchingPolicyConfig config = MatchingPolicyConfig.fromMap(policy.getRulesJson());

        List<WaitlistEntry> entries = waitlistRepository
                .findByOrganTypeAndStatusOrderByListedAtAscIdAsc(donor.getOrganType(), WaitlistStatus.ACTIVE);

        List<UUID> recipientIds = entries.stream().map(WaitlistEntry::getRecipientId).toList();
        Map<UUID, Recipient> recipients = recipientRepository.findAllById(recipientIds).stream()
                .collect(Collectors.toMap(Recipient::getId, Function.identity()));
        List<UUID> hospitalIds = entries.stream().map(WaitlistEntry::getHospitalId).distinct().toList();
        Map<UUID, Hospital> hospitals = hospitalRepository.findAllById(hospitalIds).stream()
                .collect(Collectors.toMap(Hospital::getId, Function.identity()));

        MatchingEngine.DonorSnapshot donorSnapshot = new MatchingEngine.DonorSnapshot(
                donor.getId(), donor.getDonorCode(), donor.getOrganType(), donor.getBloodGroup(),
                donor.getHlaAlleles(), retrievalHospital.getLatitude(), retrievalHospital.getLongitude()
        );

        List<MatchingEngine.CandidateSnapshot> candidateSnapshots = new ArrayList<>();
        for (WaitlistEntry w : entries) {
            Recipient r = recipients.get(w.getRecipientId());
            Hospital h = hospitals.get(w.getHospitalId());
            if (r == null || h == null) {
                continue;
            }
            candidateSnapshots.add(new MatchingEngine.CandidateSnapshot(
                    w.getId(), r.getId(), r.getSyntheticMrn(),
                    h.getId(), h.getCode(), h.getRegionCode(), h.getStatus(), h.isTransplantCapable(),
                    h.getLatitude(), h.getLongitude(),
                    r.getOrganNeeded(), r.getBloodGroup(), r.getHlaAlleles(),
                    r.isPediatricPriority(), r.isMedicallyEligible(),
                    w.getUrgencyLevel(), w.getStatus(), w.getListedAt()
            ));
        }
        candidateSnapshots.sort(Comparator.comparing(c -> c.waitlistEntryId().toString()));

        Instant referenceTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MatchingEngine.EngineResult result = MatchingEngine.evaluate(donorSnapshot, candidateSnapshots, config, referenceTime);

        Map<String, Object> inputSnapshot = new LinkedHashMap<>();
        inputSnapshot.put("referenceTime", referenceTime.toString());
        inputSnapshot.put("donor", donorSnapshot);
        inputSnapshot.put("candidates", candidateSnapshots);
        inputSnapshot.put("policyRules", policy.getRulesJson());
        String canonicalInput = CanonicalJsonSerializer.toCanonicalJson(inputSnapshot);
        String snapshotHash = CanonicalJsonSerializer.sha256Hex(canonicalInput);

        Map<String, Object> resultMap = CanonicalJsonSerializer.mapper()
                .convertValue(result, new TypeReference<>() {});
        Map<String, Object> snapshotMap = CanonicalJsonSerializer.mapper()
                .convertValue(inputSnapshot, new TypeReference<>() {});

        MatchingRun run = new MatchingRun(
                UUID.randomUUID(), donor.getId(), policy.getId(),
                policy.getPolicyCode(), policy.getVersion(),
                snapshotHash, snapshotMap, resultMap,
                result.totalCandidates(), result.eligibleCount(),
                actor.userId(), referenceTime
        );
        MatchingRun saved = matchingRunRepository.save(run);

        String policyTag = policy.getPolicyCode() + ":v" + policy.getVersion();
        auditService.record("MATCHING_RUN", saved.getId().toString(), "MATCHING_EXECUTED", actor, policyTag,
                Map.of(
                        "donorOrganId", donor.getId().toString(),
                        "policyCode", policy.getPolicyCode(),
                        "policyVersion", policy.getVersion(),
                        "inputSnapshotHash", snapshotHash,
                        "totalCandidates", result.totalCandidates(),
                        "eligibleCount", result.eligibleCount(),
                        "topCandidateWaitlistId", result.rankedEligible().isEmpty()
                                ? "NONE"
                                : result.rankedEligible().get(0).waitlistEntryId().toString()
                ));

        return new MatchingDtos.MatchingRunResponse(
                saved.getId(), saved.getDonorOrganId(),
                policy.getPolicyCode(), policy.getVersion(),
                policy.getClinicalValidationStatus(), policy.getDisclaimer(),
                snapshotHash, result.totalCandidates(), result.eligibleCount(),
                result.disqualifiedCount(), result.rankedEligible(), result.disqualified(), saved.getExecutedAt()
        );
    }

    @Transactional(readOnly = true)
    public MatchingDtos.ReproductionVerificationResponse reproduceRun(UUID runId) {
        MatchingRun run = matchingRunRepository.findById(runId)
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Matching run not found: " + runId));

        Map<String, Object> snapshot = run.getInputSnapshotJson();
        String recomputedSnapshotHash = CanonicalJsonSerializer.sha256Hex(
                CanonicalJsonSerializer.toCanonicalJson(snapshot));

        var mapper = CanonicalJsonSerializer.mapper();
        Instant referenceTime = Instant.parse(String.valueOf(snapshot.get("referenceTime")));
        MatchingEngine.DonorSnapshot donor = mapper.convertValue(snapshot.get("donor"), MatchingEngine.DonorSnapshot.class);
        List<MatchingEngine.CandidateSnapshot> candidates = mapper.convertValue(
                snapshot.get("candidates"), new TypeReference<>() {});
        Map<String, Object> rules = mapper.convertValue(snapshot.get("policyRules"), new TypeReference<>() {});
        MatchingPolicyConfig policyConfig = MatchingPolicyConfig.fromMap(rules);

        MatchingEngine.EngineResult recomputed = MatchingEngine.evaluate(donor, candidates, policyConfig, referenceTime);
        String storedResultHash = CanonicalJsonSerializer.sha256Hex(
                CanonicalJsonSerializer.toCanonicalJson(run.getResultJson()));
        String recomputedResultHash = CanonicalJsonSerializer.sha256Hex(
                CanonicalJsonSerializer.toCanonicalJson(recomputed));

        return new MatchingDtos.ReproductionVerificationResponse(
                run.getId(),
                storedResultHash.equals(recomputedResultHash) && run.getInputSnapshotHash().equals(recomputedSnapshotHash),
                run.getInputSnapshotHash(),
                recomputedSnapshotHash,
                storedResultHash,
                recomputedResultHash,
                Instant.now()
        );
    }

    @Transactional(readOnly = true)
    public MatchingDtos.FairnessSummaryResponse fairnessSummary() {
        List<MatchingRun> runs = matchingRunRepository.findAll();
        Map<String, Long> byBlood = new LinkedHashMap<>();
        Map<String, Long> byRegion = new LinkedHashMap<>();
        long eligibleTotal = 0;
        long pediatric = 0;
        long adult = 0;

        for (MatchingRun run : runs) {
            eligibleTotal += run.getEligibleCount();
            Object rankedObj = run.getResultJson().get("rankedEligible");
            if (rankedObj instanceof List<?> list && !list.isEmpty() && list.get(0) instanceof Map<?, ?> top) {
                String bg = String.valueOf(top.get("bloodGroup"));
                String reg = String.valueOf(top.get("regionCode"));
                boolean ped = Boolean.TRUE.equals(top.get("pediatricPriority"));
                byBlood.merge(bg, 1L, Long::sum);
                byRegion.merge(reg, 1L, Long::sum);
                if (ped) pediatric++;
                else adult++;
            }
        }
        return new MatchingDtos.FairnessSummaryResponse(
                runs.size(), eligibleTotal, byBlood, byRegion, pediatric, adult,
                "Descriptive outcome distribution across recorded matching runs. "
                        + "Requires statistical and clinical review against authorized policy criteria."
        );
    }

    @Transactional
    public MatchingPolicy createPolicy(MatchingDtos.CreatePolicyRequest req, AuthUser actor) {
        String code = req.policyCode().trim().toUpperCase();
        if (policyRepository.findByPolicyCodeAndVersion(code, req.version()).isPresent()) {
            throw new DomainExceptions.ConflictException("Policy version already exists: " + code + ":v" + req.version());
        }
        // Validate rules JSON deserializes cleanly into typed policy config
        MatchingPolicyConfig.fromMap(req.rulesJson());

        MatchingPolicy policy = new MatchingPolicy(
                UUID.randomUUID(), code, req.version(), req.organType().trim().toUpperCase(),
                req.clinicalValidationStatus().trim(), req.disclaimer().trim(),
                req.rulesJson(), true, actor.userId(), Instant.now()
        );
        MatchingPolicy saved = policyRepository.save(policy);
        auditService.record("MATCHING_POLICY", saved.getId().toString(), "POLICY_CREATED", actor,
                code + ":v" + saved.getVersion(),
                Map.of("policyCode", code, "version", saved.getVersion(),
                        "clinicalValidationStatus", saved.getClinicalValidationStatus()));
        return saved;
    }

    @Transactional(readOnly = true)
    public List<MatchingPolicy> listPolicies() {
        return policyRepository.findAllByOrderByPolicyCodeAscVersionDesc();
    }

    @Transactional(readOnly = true)
    public MatchingRun getRun(UUID runId) {
        return matchingRunRepository.findById(runId)
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Matching run not found: " + runId));
    }

    private MatchingPolicy resolvePolicy(String organType, String policyCode, Integer version) {
        if (policyCode != null && !policyCode.isBlank() && version != null) {
            return policyRepository.findByPolicyCodeAndVersion(policyCode.trim().toUpperCase(), version)
                    .orElseThrow(() -> new DomainExceptions.NotFoundException(
                            "Matching policy not found: " + policyCode + ":v" + version));
        }
        return policyRepository.findTopByOrganTypeAndActiveTrueOrderByVersionDesc(organType)
                .or(() -> policyRepository.findTopByOrganTypeAndActiveTrueOrderByVersionDesc("ALL"))
                .orElseThrow(() -> new DomainExceptions.NotFoundException("No active matching policy found"));
    }
}
