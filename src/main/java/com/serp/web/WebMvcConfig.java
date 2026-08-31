package com.serp.web;

import com.serp.security.JwtService;
import com.serp.service.PermissionService;
import com.serp.service.UserPermissionService;
import com.serp.web.graphql.GraphQlAuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final PermissionService permissionService;
    private final UserPermissionService userPermissionService;
    private final JwtService jwtService;

    public WebMvcConfig(
            PermissionService permissionService,
            UserPermissionService userPermissionService,
            JwtService jwtService) {
        this.permissionService = permissionService;
        this.userPermissionService = userPermissionService;
        this.jwtService = jwtService;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new RbacGuardInterceptor(permissionService, userPermissionService))
                .addPathPatterns("/api/**")
                // bkz. PROGRESS madde 115 QA bulgusu (BUG-5): "kendi hesabım" uç noktaları
                // (profil, kendi izinlerim, kendi oturumlarım, ZORUNLU ilk şifre değişimi, 2FA)
                // kullanıcı YÖNETİMİ değildir - SYSTEM modül yetkisi istememeli; aksi halde
                // SYSTEM yetkisi olmayan her kullanıcı ilk girişte şifre değiştiremeyip
                // tamamen kilitlenir.
                .excludePathPatterns("/api/users/me", "/api/users/me/**");
        registry.addInterceptor(new GraphQlAuthInterceptor(jwtService)).addPathPatterns("/graphql");
    }
}
