package com.serp.web;

import com.serp.security.JwtService;
import com.serp.service.UserPermissionService;
import com.serp.web.graphql.GraphQlAuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final UserPermissionService userPermissionService;
    private final JwtService jwtService;

    private final com.serp.repository.UserSessionRepository userSessionRepository;
    private final com.serp.repository.UserRepository userRepository;
    private final com.serp.service.CompanyEntitlementService entitlementService;
    private final com.serp.service.AuditLogService auditLogService;
    private final com.serp.service.AnnouncementService announcementService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    public WebMvcConfig(
            UserPermissionService userPermissionService,
            JwtService jwtService,
            com.serp.repository.UserSessionRepository userSessionRepository,
            com.serp.repository.UserRepository userRepository,
            com.serp.service.CompanyEntitlementService entitlementService,
            com.serp.service.AuditLogService auditLogService,
            com.serp.service.AnnouncementService announcementService,
            org.springframework.jdbc.core.JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditLogService = auditLogService;
        this.announcementService = announcementService;
        this.entitlementService = entitlementService;
        this.userPermissionService = userPermissionService;
        this.jwtService = jwtService;
        this.userSessionRepository = userSessionRepository;
        this.userRepository = userRepository;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SupportAuditInterceptor(auditLogService, announcementService)).addPathPatterns("/api/**");
        registry.addInterceptor(new SupportRestrictionInterceptor()).addPathPatterns("/api/**");
        registry.addInterceptor(new TenantRateLimitInterceptor(jdbcTemplate)).addPathPatterns("/api/**");
        registry.addInterceptor(new RbacGuardInterceptor(userPermissionService, entitlementService))
                .addPathPatterns("/api/**")
                // bkz. PROGRESS madde 115 QA bulgusu (BUG-5): "kendi hesabım" uç noktaları
                // (profil, kendi izinlerim, kendi oturumlarım, ZORUNLU ilk şifre değişimi, 2FA)
                // kullanıcı YÖNETİMİ değildir - SYSTEM modül yetkisi istememeli; aksi halde
                // SYSTEM yetkisi olmayan her kullanıcı ilk girişte şifre değiştiremeyip
                // tamamen kilitlenir.
                .excludePathPatterns("/api/users/me", "/api/users/me/**");
        registry.addInterceptor(new GraphQlAuthInterceptor(jwtService, userSessionRepository, userRepository)).addPathPatterns("/graphql");
    }
}
