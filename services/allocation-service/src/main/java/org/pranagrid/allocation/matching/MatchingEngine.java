package org.pranagrid.allocation.matching;

import org.pranagrid.allocation.hospital.HospitalStatus;
import org.pranagrid.allocation.recipient.BloodGroup;
import org.pranagrid.allocation.recipient.OrganType;
import org.pranagrid.allocation.waitlist.WaitlistStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure, deterministic, explainable medical matching engine.
 *
 * Separation of concerns:
 *   1. Hard medical/operational eligibility gates (pass/fail with explicit reasons).
 *   2. Configurable policy-driven ranking criteria (loaded from versioned MatchingPolicy JSONB).
 *   3. Deterministic tie-breaking (listedAt ASC, then waitlistEntryId ASC).
 *
 * Never embeds hardcoded clinical weights.
 */
public final class MatchingEngine {

    public record DonorSnapshot(
            UUID donorOrganId,
            String donorCode,
            OrganType organType,
            BloodGroup bloodGroup,
            List<String> hlaAlleles,
            double retrievalLatitude,
            double retrievalLongitude
    ) {}

    public record CandidateSnapshot(
            UUID waitlistEntryId,
            UUID recipientId,
            String syntheticMrn,
            UUID hospitalId,
            String hospitalCode,
            String regionCode,
            HospitalStatus hospitalStatus,
            boolean hospitalTransplantCapable,
            double hospitalLatitude,
            double hospitalLongitude,
            OrganType organNeeded,
            BloodGroup bloodGroup,
            List<String> hlaAlleles,
            boolean pediatricPriority,
            boolean medicallyEligible,
            int urgencyLevel,
            WaitlistStatus waitlistStatus,
            Instant listedAt
    ) {}

    public record CandidateEvaluation(
            int rank,
            UUID waitlistEntryId,
            UUID recipientId,
            String syntheticMrn,
            UUID hospitalId,
            String hospitalCode,
            String regionCode,
            BloodGroup bloodGroup,
            boolean pediatricPriority,
            int urgencyLevel,
            boolean eligible,
            double totalScore,
            double distanceKm,
            int hlaMatchedAlleles,
            long waitingDays,
            Map<String, Boolean> hardConstraintChecks,
            List<String> disqualificationReasons,
            Map<String, Double> scoreBreakdown,
            Instant listedAt
    ) {}

    public record EngineResult(
            int totalCandidates,
            int eligibleCount,
            int disqualifiedCount,
            List<CandidateEvaluation> rankedEligible,
            List<CandidateEvaluation> disqualified
    ) {}

    private MatchingEngine() {}

    public static EngineResult evaluate(DonorSnapshot donor,
                                        List<CandidateSnapshot> candidates,
                                        MatchingPolicyConfig policy,
                                        Instant referenceTime) {
        var hc = policy.hardConstraints();
        var rc = policy.rankingCriteria();
        Set<String> donorHla = new HashSet<>(donor.hlaAlleles() == null ? List.of() : donor.hlaAlleles());

        List<CandidateEvaluation> eligible = new ArrayList<>();
        List<CandidateEvaluation> disqualified = new ArrayList<>();

        for (CandidateSnapshot c : candidates) {
            Map<String, Boolean> checks = new LinkedHashMap<>();
            List<String> reasons = new ArrayList<>();

            double distanceKm = GeoDistance.haversineKm(
                    donor.retrievalLatitude(), donor.retrievalLongitude(),
                    c.hospitalLatitude(), c.hospitalLongitude()
            );

            boolean organOk = donor.organType() == c.organNeeded();
            checks.put("exactOrganMatch", organOk);
            if (hc.requireExactOrganMatch() && !organOk) {
                reasons.add("Organ mismatch: donor=" + donor.organType() + ", needed=" + c.organNeeded());
            }

            boolean bloodOk = BloodCompatibility.isCompatible(donor.bloodGroup(), c.bloodGroup());
            checks.put("bloodGroupCompatible", bloodOk);
            if (hc.requireBloodGroupCompatibility() && !bloodOk) {
                reasons.add("Incompatible blood group: donor=" + donor.bloodGroup().getLabel()
                        + ", recipient=" + c.bloodGroup().getLabel());
            }

            boolean medEligible = c.medicallyEligible();
            checks.put("medicallyEligible", medEligible);
            if (hc.requireMedicallyEligible() && !medEligible) {
                reasons.add("Recipient is marked medically ineligible");
            }

            boolean waitlistOk = c.waitlistStatus() == WaitlistStatus.ACTIVE;
            checks.put("waitlistActive", waitlistOk);
            if (hc.requireActiveWaitlist() && !waitlistOk) {
                reasons.add("Waitlist status is not ACTIVE: " + c.waitlistStatus());
            }

            boolean hospitalActive = c.hospitalStatus() == HospitalStatus.ACTIVE;
            checks.put("hospitalActive", hospitalActive);
            if (hc.requireActiveReceivingHospital() && !hospitalActive) {
                reasons.add("Receiving hospital is not ACTIVE: " + c.hospitalStatus());
            }

            boolean transplantCapable = c.hospitalTransplantCapable();
            checks.put("hospitalTransplantCapable", transplantCapable);
            if (hc.requireTransplantCapableHospital() && !transplantCapable) {
                reasons.add("Receiving hospital is not marked transplant-capable");
            }

            boolean distanceOk = hc.maxDistanceKm() <= 0 || distanceKm <= hc.maxDistanceKm();
            checks.put("withinMaxDistance", distanceOk);
            if (!distanceOk) {
                reasons.add("Distance " + distanceKm + " km exceeds max allowed " + hc.maxDistanceKm() + " km");
            }

            int hlaMatched = 0;
            if (c.hlaAlleles() != null) {
                Set<String> recHla = new HashSet<>(c.hlaAlleles());
                recHla.retainAll(donorHla);
                hlaMatched = recHla.size();
            }

            long waitingDays = Math.max(0L, Duration.between(c.listedAt(), referenceTime).toDays());

            if (!reasons.isEmpty()) {
                disqualified.add(new CandidateEvaluation(
                        0, c.waitlistEntryId(), c.recipientId(), c.syntheticMrn(),
                        c.hospitalId(), c.hospitalCode(), c.regionCode(),
                        c.bloodGroup(), c.pediatricPriority(), c.urgencyLevel(),
                        false, 0.0, distanceKm, hlaMatched, waitingDays,
                        checks, reasons, Map.of(), c.listedAt()
                ));
                continue;
            }

            double urgencyScore = round2(c.urgencyLevel() * rc.urgencyMultiplier());
            double pediatricScore = c.pediatricPriority() ? round2(rc.pediatricBonus()) : 0.0;
            double hlaScore = round2(hlaMatched * rc.hlaMatchPointsPerAllele());
            double waitingScore = round2(Math.min(waitingDays * rc.waitingDaysPointsPerDay(), rc.maxWaitingDaysPoints()));
            double distancePenalty = round2(-(distanceKm / 100.0) * rc.distancePenaltyPer100Km());
            double totalScore = round2(urgencyScore + pediatricScore + hlaScore + waitingScore + distancePenalty);

            Map<String, Double> breakdown = new LinkedHashMap<>();
            breakdown.put("urgencyScore", urgencyScore);
            breakdown.put("pediatricBonus", pediatricScore);
            breakdown.put("hlaCompatibilityScore", hlaScore);
            breakdown.put("waitingTimeScore", waitingScore);
            breakdown.put("distanceAdjustment", distancePenalty);

            eligible.add(new CandidateEvaluation(
                    0, c.waitlistEntryId(), c.recipientId(), c.syntheticMrn(),
                    c.hospitalId(), c.hospitalCode(), c.regionCode(),
                    c.bloodGroup(), c.pediatricPriority(), c.urgencyLevel(),
                    true, totalScore, distanceKm, hlaMatched, waitingDays,
                    checks, List.of(), breakdown, c.listedAt()
            ));
        }

        // Strict deterministic ranking and tie-breaking
        Comparator<CandidateEvaluation> comparator = Comparator
                .comparingDouble(CandidateEvaluation::totalScore).reversed()
                .thenComparing(CandidateEvaluation::listedAt)
                .thenComparing(e -> e.waitlistEntryId().toString());

        eligible.sort(comparator);
        disqualified.sort(Comparator.comparing(e -> e.waitlistEntryId().toString()));

        List<CandidateEvaluation> ranked = new ArrayList<>(eligible.size());
        for (int i = 0; i < eligible.size(); i++) {
            CandidateEvaluation e = eligible.get(i);
            ranked.add(new CandidateEvaluation(
                    i + 1, e.waitlistEntryId(), e.recipientId(), e.syntheticMrn(),
                    e.hospitalId(), e.hospitalCode(), e.regionCode(),
                    e.bloodGroup(), e.pediatricPriority(), e.urgencyLevel(),
                    true, e.totalScore(), e.distanceKm(), e.hlaMatchedAlleles(), e.waitingDays(),
                    e.hardConstraintChecks(), e.disqualificationReasons(), e.scoreBreakdown(), e.listedAt()
            ));
        }

        return new EngineResult(candidates.size(), ranked.size(), disqualified.size(), ranked, disqualified);
    }

    private static double round2(double val) {
        return BigDecimal.valueOf(val).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
