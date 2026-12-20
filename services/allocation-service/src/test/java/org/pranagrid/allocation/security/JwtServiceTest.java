package org.pranagrid.allocation.security;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private static final String VALID_SECRET = "pranagrid-unit-test-secret-key-at-least-32-bytes-long";

    @Test
    void issuesAndValidatesJwtWithHospitalScope() {
        JwtService jwt = new JwtService(VALID_SECRET, "pranagrid-test", 30);
        UUID userId = UUID.randomUUID();
        UUID hospitalId = UUID.randomUUID();
        AuthUser user = new AuthUser(userId, "coord@hospital.org", Role.HOSPITAL_COORDINATOR, hospitalId);

        String token = jwt.issueToken(user);
        assertTrue(jwt.isValid(token));

        AuthUser parsed = jwt.parseAndValidate(token);
        assertEquals(userId, parsed.userId());
        assertEquals("coord@hospital.org", parsed.email());
        assertEquals(Role.HOSPITAL_COORDINATOR, parsed.role());
        assertEquals(hospitalId, parsed.hospitalId());
    }

    @Test
    void rejectsTamperedTokenWrongIssuerAndShortSecret() {
        JwtService jwt = new JwtService(VALID_SECRET, "pranagrid-test", 30);
        JwtService otherIssuer = new JwtService(VALID_SECRET, "other-issuer", 30);
        AuthUser user = new AuthUser(UUID.randomUUID(), "a@b.org", Role.SUPER_ADMIN, null);

        String token = jwt.issueToken(user);
        String[] parts = token.split("\\.");
        char flipped = parts[2].charAt(0) == 'A' ? 'B' : 'A';
        String tamperedSig = parts[0] + "." + parts[1] + "." + flipped + parts[2].substring(1);
        assertFalse(jwt.isValid(tamperedSig));
        assertFalse(otherIssuer.isValid(token));
        assertThrows(IllegalStateException.class, () -> new JwtService("too-short", "pranagrid-test", 30));
    }
}
