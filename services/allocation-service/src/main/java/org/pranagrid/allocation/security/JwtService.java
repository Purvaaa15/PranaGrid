package org.pranagrid.allocation.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final String issuer;
    private final long expiryMinutes;

    public JwtService(
            @Value("${pranagrid.security.jwt.secret}") String secret,
            @Value("${pranagrid.security.jwt.issuer:pranagrid-local}") String issuer,
            @Value("${pranagrid.security.jwt.expiry-minutes:60}") long expiryMinutes) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET must be configured and at least 32 bytes long");
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.issuer = issuer;
        this.expiryMinutes = expiryMinutes;
    }

    public String issueToken(AuthUser user) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .issuer(issuer)
                .subject(user.userId().toString())
                .claim("email", user.email())
                .claim("role", user.role().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(expiryMinutes, ChronoUnit.MINUTES)));
        if (user.hospitalId() != null) {
            builder.claim("hospitalId", user.hospitalId().toString());
        }
        return builder.signWith(signingKey).compact();
    }

    public AuthUser parseAndValidate(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(issuer)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        UUID userId = UUID.fromString(claims.getSubject());
        String email = claims.get("email", String.class);
        Role role = Role.valueOf(claims.get("role", String.class));
        String hospitalStr = claims.get("hospitalId", String.class);
        UUID hospitalId = (hospitalStr != null && !hospitalStr.isBlank()) ? UUID.fromString(hospitalStr) : null;
        return new AuthUser(userId, email, role, hospitalId);
    }

    public boolean isValid(String token) {
        try {
            parseAndValidate(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    public long getExpiryMinutes() {
        return expiryMinutes;
    }
}
