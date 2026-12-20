-- =============================================================================
-- Seed Policy: UNVALIDATED SYNTHETIC DEMO POLICY
-- =============================================================================
-- IMPORTANT: These weights are strictly illustrative placeholders for local
-- software testing and deterministic reproduction. They are NOT approved
-- clinical allocation weights and must NEVER be used for real patients.
-- Replace with officially authorized NOTTO/ROTTO policy versions before any
-- clinical pilot.
-- =============================================================================

INSERT INTO matching_policies (
    id,
    policy_code,
    version,
    organ_type,
    clinical_validation_status,
    disclaimer,
    rules_json,
    active,
    created_at
) VALUES (
    '11111111-1111-1111-1111-111111111101',
    'DEV_DEMO_POLICY',
    1,
    'ALL',
    'UNVALIDATED_SYNTHETIC_DEMO',
    'NON-CLINICAL DEMONSTRATION POLICY ONLY. Weights are configurable synthetic placeholders and NOT authorized medical/NOTTO rules.',
    '{
      "hardConstraints": {
        "requireBloodGroupCompatibility": true,
        "requireMedicallyEligible": true,
        "requireActiveWaitlist": true,
        "requireActiveReceivingHospital": true,
        "requireTransplantCapableHospital": true,
        "requireExactOrganMatch": true,
        "maxDistanceKm": 1500
      },
      "rankingCriteria": {
        "urgencyMultiplier": 100,
        "pediatricBonus": 50,
        "hlaMatchPointsPerAllele": 15,
        "waitingDaysPointsPerDay": 1,
        "maxWaitingDaysPoints": 365,
        "distancePenaltyPer100Km": 5
      },
      "tieBreaker": "WAITLIST_LISTED_AT_ASC_THEN_ENTRY_ID_ASC"
    }'::jsonb,
    TRUE,
    TIMESTAMPTZ '2026-01-01T00:00:00Z'
);
