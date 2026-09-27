package com.serp.security;

import com.serp.domain.user.UserRole;
import com.serp.repository.CompanyRepository;
import com.serp.repository.UserCompanyMembershipRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.UserSessionRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authorization: Bearer &lt;jwt&gt; başlığını veya HttpOnly {@code serp_token} çerezini ({@link AuthTokens}) okuyup
 * SecurityContext'e Authentication yerlestirir.
 *
 * <p>Çoklu şirket: token kapsamı ({@code scp}) doğrulanır. PENDING (şirket seçilmemiş) token yalnız şirket seçimi/çıkış
 * uçlarında, PLATFORM token yalnız platform yöneticisi için {@code /api/platform} ve {@code /api/auth} altında geçerlidir.
 * COMPANY token'da kullanıcının o şirkette aktif üyeliği ve şirketin kullanılabilir (ACTIVE / süresi dolmamış TRIAL) olması
 * her istekte veritabanından doğrulanır; istemcinin gönderdiği şirket bilgisine güvenilmez.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserSessionRepository userSessionRepository;
    private final UserRepository userRepository;
    private final UserCompanyMembershipRepository membershipRepository;
    private final CompanyRepository companyRepository;
    private final com.serp.service.SystemParameterService systemParameterService;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            UserSessionRepository userSessionRepository,
            UserRepository userRepository,
            UserCompanyMembershipRepository membershipRepository,
            CompanyRepository companyRepository,
            com.serp.service.SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
        this.jwtService = jwtService;
        this.userSessionRepository = userSessionRepository;
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.companyRepository = companyRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String token = AuthTokens.resolve(request);
        if (token != null) {
            try {
                Claims claims = jwtService.parseClaims(token);
                Long sessionId = claims.get("sid", Long.class);
                // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
                // REFACTORING" bölüm 9.C/9.E (UserSession.java sınıf yorumu) - oturum iptal edilmişse (revoked_at dolu)
                // JWT'nin KENDİ süresi henüz dolmamış olsa bile istek reddedilir. `sessionId == null` - V67'DEN ÖNCE
                // üretilmiş eski token'lar için geriye dönük uyumluluk.
                if (sessionId != null && userSessionRepository.findByIdAndRevokedAtIsNull(sessionId).isEmpty()) {
                    SecurityContextHolder.clearContext();
                    filterChain.doFilter(request, response);
                    return;
                }
                if (sessionId != null) {
                    userSessionRepository.findById(sessionId).ifPresent(s -> {
                        s.setLastSeenAt(LocalDateTime.now());
                        userSessionRepository.save(s);
                    });
                }
                Long userId = claims.get("userId", Long.class);
                Long companyId = claims.get("companyId", Long.class);
                String scope = claims.get("scp", String.class);
                if (scope == null) {
                    scope = AuthenticatedPrincipal.COMPANY;
                }
                boolean support = Boolean.TRUE.equals(claims.get("sup", Boolean.class));
                boolean configOnly = Boolean.TRUE.equals(claims.get("cfg", Boolean.class));
                // bkz. PROGRESS madde 130 (test.md BUG-C-004) - kullanıcı her istekte yeniden yüklenip aktifliği doğrulanır.
                var user = userId == null ? null : userRepository.findById(userId).orElse(null);
                if (userId != null) {
                    boolean usable = user != null
                            && Boolean.TRUE.equals(user.getIsActive())
                            && user.getStatus() != com.serp.domain.user.UserStatus.INACTIVE
                            && user.getStatus() != com.serp.domain.user.UserStatus.LOCKED;
                    if (!usable) {
                        SecurityContextHolder.clearContext();
                        filterChain.doFilter(request, response);
                        return;
                    }
                }
                if (!scopeAllowed(scope, request.getRequestURI(), user, companyId, userId, support)) {
                    SecurityContextHolder.clearContext();
                    filterChain.doFilter(request, response);
                    return;
                }
                AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                        userId,
                        companyId,
                        claims.getSubject(),
                        UserRole.valueOf(claims.get("role", String.class)),
                        sessionId,
                        scope,
                        support,
                        configOnly);
                var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + principal.role()));
                var authentication = new UsernamePasswordAuthenticationToken(principal, null, authorities);
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (JwtException | IllegalArgumentException e) {
                // Gecersiz/suresi dolmus token: kimliksiz devam edilir, asagida authorizeHttpRequests 401 doner.
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }

    /** Kapsama göre erişim: PENDING → yalnız şirket seçimi/çıkış; PLATFORM → yalnız platform yöneticisi + /api/platform, /api/auth; COMPANY → üyelik + şirket durumu. */
    private boolean scopeAllowed(String scope, String uri, com.serp.domain.user.User user, Long companyId, Long userId, boolean support) {
        if (AuthenticatedPrincipal.PENDING.equals(scope)) {
            return uri.equals("/api/auth/companies") || uri.equals("/api/auth/select-company") || uri.equals("/api/auth/logout");
        }
        if (AuthenticatedPrincipal.SETUP.equals(scope)) {
            return uri.equals("/api/users/me") || uri.equals("/api/users/me/totp/enroll") || uri.equals("/api/users/me/totp/enable")
                    || uri.equals("/api/auth/logout");
        }
        if (AuthenticatedPrincipal.PLATFORM.equals(scope)) {
            boolean admin = user != null && Boolean.TRUE.equals(user.getIsPlatformAdmin());
            return admin && (uri.startsWith("/api/platform") || uri.startsWith("/api/auth/") || uri.equals("/api/users/me")
                    || uri.startsWith("/api/users/me/"));
        }
        if (companyId == null || userId == null) {
            return false;
        }
        if (support) {
            // Destek oturumu: kullanıcı platform yöneticisi olmalı; şirket kullanılabilir olmalı ve destek erişimine izin vermiş olmalı.
            boolean admin = user != null && Boolean.TRUE.equals(user.getIsPlatformAdmin());
            return admin && companyRepository.findById(companyId).map(c -> c.usable()).orElse(false)
                    && systemParameterService.getBoolean(companyId, "SYS_SUPPORT_ACCESS_ENABLED", true);
        }
        boolean homeCompany = user != null && companyId.equals(user.getCompanyId());
        boolean member = membershipRepository.findByUserIdAndCompanyId(userId, companyId)
                .map(m -> Boolean.TRUE.equals(m.getIsActive()))
                .orElse(homeCompany);
        if (!member) {
            return false;
        }
        return companyRepository.findById(companyId).map(c -> c.usable()).orElse(false);
    }
}
