package org.pranagrid.allocation.matching;

import org.pranagrid.allocation.common.CanonicalJsonSerializer;

import java.util.Map;

public record MatchingPolicyConfig(
        HardConstraints hardConstraints,
        RankingCriteria rankingCriteria,
        String tieBreaker
) {
    public record HardConstraints(
            boolean requireBloodGroupCompatibility,
            boolean requireMedicallyEligible,
            boolean requireActiveWaitlist,
            boolean requireActiveReceivingHospital,
            boolean requireTransplantCapableHospital,
            boolean requireExactOrganMatch,
            double maxDistanceKm
    ) {}

    public record RankingCriteria(
            double urgencyMultiplier,
            double pediatricBonus,
            double hlaMatchPointsPerAllele,
            double waitingDaysPointsPerDay,
            double maxWaitingDaysPoints,
            double distancePenaltyPer100Km
    ) {}

    public static MatchingPolicyConfig fromMap(Map<String, Object> rules) {
        return CanonicalJsonSerializer.mapper().convertValue(rules, MatchingPolicyConfig.class);
    }
}
