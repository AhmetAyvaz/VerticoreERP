package com.serp.security;

import com.serp.domain.user.UserRole;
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

/** Authorization: Bearer &lt;jwt&gt; header'ini okuyup SecurityContext'e Authentication yerlestirir. */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserSessionRepository userSessionRepository;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(
            JwtService jwtService, UserSessionRepository userSessionRepository, UserRepository userRepository) {
        this.jwtService = jwtService;
        this.userSessionRepository = userSessionRepository;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            String token = header.substring(BEARER_PREFIX.length());
            try {
                Claims claims = jwtService.parseClaims(token);
                Long sessionId = claims.get("sid", Long.class);
                // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ
                // MODÜLÜ SYSTEM REFACTORING" bölüm 9.C/9.E (UserSession.java sınıf yorumu) -
                // oturum iptal edilmişse (revoked_at dolu) JWT'nin KENDİ süresi henüz
                // dolmamış olsa bile istek reddedilir. `sessionId == null` - V67'DEN ÖNCE
                // üretilmiş, geçiş dönemine ait eski bir token (henüz `sid` claim'i yok) -
                // GERİYE DÖNÜK UYUMLULUK için (mevcut oturumları anında düşürmemek adına)
                // bu tek durumda oturum kontrolü ATLANIR; token kendi doğal süresinde
                // (varsayılan 8 saat) zaten geçersiz olacaktır.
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
                // bkz. PROGRESS madde 130 (test.md BUG-C-004) - oturum iptaline EK olarak
                // kullanıcının kendisi de her istekte yeniden yüklenip aktifliği doğrulanır:
                // pasife alınan / kilitlenen / silinen kullanıcı, oturumu ayrıca revoke
                // edilmese bile (ör. eski `sid`siz token, LOCKED durumu) hiçbir istek yapamaz.
                Long userId = claims.get("userId", Long.class);
                if (userId != null) {
                    var user = userRepository.findById(userId).orElse(null);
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
                AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                        claims.get("userId", Long.class),
                        claims.get("companyId", Long.class),
                        claims.getSubject(),
                        UserRole.valueOf(claims.get("role", String.class)),
                        sessionId);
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
}
