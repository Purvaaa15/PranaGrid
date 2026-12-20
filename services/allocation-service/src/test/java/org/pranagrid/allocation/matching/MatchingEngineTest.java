package org.pranagrid.allocation.matching;

import org.junit.jupiter.api.Test;
import org.pranagrid.allocation.common.CanonicalJsonSerializer;
import org.pranagrid.allocation.hospital.HospitalStatus;
import org.pranagrid.allocation.recipient.BloodGroup;
import org.pranagrid.allocation.recipient.OrganType;
import org.pranagrid.allocation.waitlist.WaitlistStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MatchingEngineTest {

    private static MatchingPolicyConfig demoPolicy() {
        return new MatchingPolicyConfig(
                new MatchingPolicyConfig.HardConstraints(true, true, true, true, true, true, 1500.0),
                new MatchingPolicyConfig.RankingCriteria(100.0, 50.0, 15.0, 1.0, 365.0, 5.0),
                "WAITLIST_LISTED_AT_ASC_THEN_ENTRY_ID_ASC"
        );
    }

    private static MatchingEngine.DonorSnapshot donor(BloodGroup bg) {
        return new MatchingEngine.DonorSnapshot(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "DON-SYN-001", OrganType.KIDNEY, bg,
                List.of("A*01", "B*08", "DRB1*03"),
                28.6139, 77.2090 // New Delhi
        );
    }

    @Test
    void filtersHardConstraintsAndExplainsDisqualifications() {
        Instant ref = Instant.parse("2026-12-20T12:00:00Z");
        var compatible = new MatchingEngine.CandidateSnapshot(
                UUID.fromString("00000000-0000-0000-0000-000000000101"),
                UUID.randomUUID(), "MRN-OK", UUID.randomUUID(), "HOSP-DEL", "NORTH",
                HospitalStatus.ACTIVE, true, 28.6139, 77.2090,
                OrganType.KIDNEY, BloodGroup.A_POS, List.of("A*01", "B*08"),
                false, true, 4, WaitlistStatus.ACTIVE, ref.minusSeconds(86400 * 30L)
        );
        var wrongBlood = new MatchingEngine.CandidateSnapshot(
                UUID.fromString("00000000-0000-0000-0000-000000000102"),
                UUID.randomUUID(), "MRN-BAD-BG", UUID.randomUUID(), "HOSP-DEL", "NORTH",
                HospitalStatus.ACTIVE, true, 28.6139, 77.2090,
                OrganType.KIDNEY, BloodGroup.B_POS, List.of("A*01"),
                true, true, 5, WaitlistStatus.ACTIVE, ref.minusSeconds(86400 * 100L)
        );
        var inactiveHospital = new MatchingEngine.CandidateSnapshot(
                UUID.fromString("00000000-0000-0000-0000-000000000103"),
                UUID.randomUUID(), "MRN-INACT-HOSP", UUID.randomUUID(), "HOSP-OLD", "NORTH",
                HospitalStatus.SUSPENDED, true, 28.6139, 77.2090,
                OrganType.KIDNEY, BloodGroup.A_POS, List.of(),
                false, true, 5, WaitlistStatus.ACTIVE, ref.minusSeconds(86400 * 20L)
        );

        var result = MatchingEngine.evaluate(donor(BloodGroup.A_NEG),
                List.of(compatible, wrongBlood, inactiveHospital), demoPolicy(), ref);

        assertEquals(3, result.totalCandidates());
        assertEquals(1, result.eligibleCount());
        assertEquals(2, result.disqualifiedCount());
        assertEquals("MRN-OK", result.rankedEligible().get(0).syntheticMrn());
        assertEquals(1, result.rankedEligible().get(0).rank());
        // 4*100 + 0 + 2*15 + 30*1 - 0 = 460
        assertEquals(460.0, result.rankedEligible().get(0).totalScore());
        assertTrue(result.disqualified().stream()
                .anyMatch(d -> d.disqualificationReasons().stream().anyMatch(r -> r.contains("Incompatible blood group"))));
        assertTrue(result.disqualified().stream()
                .anyMatch(d -> d.disqualificationReasons().stream().anyMatch(r -> r.contains("not ACTIVE"))));
    }

    @Test
    void pediatricBonusAndDeterministicTieBreakerWorkCorrectly() {
        Instant ref = Instant.parse("2026-12-20T12:00:00Z");
        var earlierId = UUID.fromString("00000000-0000-0000-0000-000000000202");
        var laterId = UUID.fromString("00000000-0000-0000-0000-000000000201");

        var tieEarlier = new MatchingEngine.CandidateSnapshot(
                earlierId, UUID.randomUUID(), "MRN-EARLIER", UUID.randomUUID(), "H1", "NORTH",
                HospitalStatus.ACTIVE, true, 28.6139, 77.2090,
                OrganType.KIDNEY, BloodGroup.O_POS, List.of(),
                false, true, 3, WaitlistStatus.ACTIVE, ref.minusSeconds(86400 * 10L)
        );
        var tieLater = new MatchingEngine.CandidateSnapshot(
                laterId, UUID.randomUUID(), "MRN-LATER", UUID.randomUUID(), "H1", "NORTH",
                HospitalStatus.ACTIVE, true, 28.6139, 77.2090,
                OrganType.KIDNEY, BloodGroup.O_POS, List.of(),
                false, true, 3, WaitlistStatus.ACTIVE, ref.minusSeconds(86400 * 10L)
        );
        var pediatric = new MatchingEngine.CandidateSnapshot(
                UUID.fromString("00000000-0000-0000-0000-000000000203"),
                UUID.randomUUID(), "MRN-PED", UUID.randomUUID(), "H1", "NORTH",
                HospitalStatus.ACTIVE, true, 28.6139, 77.2090,
                OrganType.KIDNEY, BloodGroup.O_POS, List.of(),
                true, true, 3, WaitlistStatus.ACTIVE, ref.minusSeconds(86400 * 10L)
        );

        var r1 = MatchingEngine.evaluate(donor(BloodGroup.O_NEG), List.of(tieEarlier, pediatric, tieLater), demoPolicy(), ref);
        var r2 = MatchingEngine.evaluate(donor(BloodGroup.O_NEG), List.of(tieLater, tieEarlier, pediatric), demoPolicy(), ref);

        assertEquals("MRN-PED", r1.rankedEligible().get(0).syntheticMrn());
        assertEquals(360.0, r1.rankedEligible().get(0).totalScore());
        // Bit-for-bit identical canonical output regardless of input ordering
        assertEquals(
                CanonicalJsonSerializer.sha256Hex(CanonicalJsonSerializer.toCanonicalJson(r1)),
                CanonicalJsonSerializer.sha256Hex(CanonicalJsonSerializer.toCanonicalJson(r2))
        );
    }

    @Test
    void bloodCompatibilityMatrixRespectsUniversalDonorAndRecipient() {
        assertTrue(BloodCompatibility.isCompatible(BloodGroup.O_NEG, BloodGroup.AB_POS));
        assertTrue(BloodCompatibility.isCompatible(BloodGroup.O_NEG, BloodGroup.O_NEG));
        assertFalse(BloodCompatibility.isCompatible(BloodGroup.AB_POS, BloodGroup.O_NEG));
        assertFalse(BloodCompatibility.isCompatible(BloodGroup.A_POS, BloodGroup.A_NEG));
        assertTrue(BloodCompatibility.isCompatible(BloodGroup.A_NEG, BloodGroup.AB_POS));
    }
}
