package com.serp.security;

import com.serp.domain.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Stateless JWT uretimi/dogrulamasi (bkz. serp-spec.md SS2A "Spring
 * Security + OAuth2 / JWT" ve SS15 ek gorev 12). Faz 1'de harici bir
 * OAuth2 yetkilendirme sunucusu yerine, uygulamanin kendi imzaladigi
 * (HS256) tokenlar kullanilir.
 */
@Service
public class JwtService {

    private final SecretKey key;
    private final long expirationMillis;

    public JwtService(
            @Value("${serp.security.jwt.secret:dev-only-secret-change-in-production-min-32-bytes-long!!}") String secret,
            @Value("${serp.security.jwt.expiration-minutes:480}") long expirationMinutes) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMillis = expirationMinutes * 60_000;
    }

    public String generateToken(User user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.getUsername())
                .claim("userId", user.getId())
                .claim("companyId", user.getCompanyId())
                .claim("role", user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(expirationMillis)))
                .signWith(key)
                .compact();
    }

    /** Gecersiz/suresi dolmus token icin JwtException firlatir. */
    public Claims parseClaims(String token) throws JwtException {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }
}
