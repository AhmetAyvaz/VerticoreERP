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

    public java.time.Duration lifetime() {
        return java.time.Duration.ofMillis(expirationMillis);
    }

    public JwtService(
            @Value("${serp.security.jwt.secret:dev-only-secret-change-in-production-min-32-bytes-long!!}") String secret,
            @Value("${serp.security.jwt.expiration-minutes:480}") long expirationMinutes,
            @Value("${serp.env:dev}") String environment) {
        // Üretimde (SERP_ENV=prod) koda gömülü geliştirme anahtarıyla açılış engellenir; anahtar en az 32 bayt olmalıdır.
        if ("prod".equalsIgnoreCase(environment) && secret.startsWith("dev-only-secret")) {
            throw new IllegalStateException("Üretimde SERP_JWT_SECRET (serp.security.jwt.secret) ortam değişkeni tanımlanmalıdır; varsayılan geliştirme anahtarı kullanılamaz.");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMillis = expirationMinutes * 60_000;
    }

    /** bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
     * REFACTORING" bölüm 9.C/9.E (UserSession.java sınıf yorumu) - token'ın hangi
     * {@code user_sessions} satırına ait olduğunu taşıyan `sid` claim'i, oturumun anlık
     * iptalini (JWT'nin kendi süresi henüz dolmamış olsa bile) mümkün kılar. */
    public String generateToken(User user, Long sessionId) {
        return generateToken(user, sessionId, user.getCompanyId(), user.getRole(), AuthenticatedPrincipal.COMPANY);
    }

    /** Çoklu şirket: aktif şirket, o şirketteki üyelik rolü ve oturum kapsamı (COMPANY / PENDING / PLATFORM) token'a yazılır. */
    public String generateToken(User user, Long sessionId, Long companyId, com.serp.domain.user.UserRole role, String scope) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.getUsername())
                .claim("userId", user.getId())
                .claim("companyId", companyId)
                .claim("role", role.name())
                .claim("scp", scope)
                .claim("sid", sessionId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(expirationMillis)))
                .signWith(key)
                .compact();
    }

    /** Destek oturumu: platform yöneticisi kendi kimliğiyle şirkette ADMIN yetkisiyle çalışır; belirtilen dakika sonra token biter. */
    public String generateSupportToken(User user, Long sessionId, Long companyId, int minutes) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.getUsername())
                .claim("userId", user.getId())
                .claim("companyId", companyId)
                .claim("role", com.serp.domain.user.UserRole.ADMIN.name())
                .claim("scp", AuthenticatedPrincipal.COMPANY)
                .claim("sup", true)
                .claim("sid", sessionId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(minutes * 60L)))
                .signWith(key)
                .compact();
    }

    /** Yapılandırma erişimi: destek oturumundan AYRI, dar kapsamlı - platform personeli şirketin "ortamına girmeden"
     * yalnızca SYSTEM.* ekranlarını düzenler (bkz. AuthenticatedPrincipal#configOnly, RbacGuardInterceptor). */
    public String generateConfigToken(User user, Long sessionId, Long companyId, int minutes) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.getUsername())
                .claim("userId", user.getId())
                .claim("companyId", companyId)
                .claim("role", com.serp.domain.user.UserRole.ADMIN.name())
                .claim("scp", AuthenticatedPrincipal.COMPANY)
                .claim("cfg", true)
                .claim("sid", sessionId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(minutes * 60L)))
                .signWith(key)
                .compact();
    }

    /** Gecersiz/suresi dolmus token icin JwtException firlatir. */
    public Claims parseClaims(String token) throws JwtException {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }
}
