package com.attendiq.security;

import com.attendiq.config.AttendIQProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long accessExpirationSeconds;

    public JwtService(AttendIQProperties properties) {
        this.signingKey = deriveKey(properties.getJwt().getSecret());
        this.accessExpirationSeconds = properties.getJwt().getAccessExpirationSeconds();
    }

    private static SecretKey deriveKey(String secret) {
        try {
            byte[] raw = secret.getBytes(StandardCharsets.UTF_8);
            if (raw.length < 64) {
                MessageDigest md = MessageDigest.getInstance("SHA-512");
                raw = md.digest(raw);
            }
            return Keys.hmacShaKeyFor(raw);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize JWT signing key", e);
        }
    }

    public String generateAccessToken(UserPrincipal principal) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(accessExpirationSeconds);
        return Jwts.builder()
                .subject(String.valueOf(principal.getId()))
                .claim("email", principal.getEmail())
                .claim("role", principal.getRole().name())
                .claim("institutionId", principal.getInstitutionId())
                .claim("sessionVersion", principal.getSessionVersion())
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(signingKey, Jwts.SIG.HS512)
                .compact();
    }

    public Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public long getAccessExpirationSeconds() {
        return accessExpirationSeconds;
    }
}
