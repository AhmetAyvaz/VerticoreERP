package com.serp.web;

import com.serp.security.JwtService;
import com.serp.service.PermissionService;
import com.serp.web.graphql.GraphQlAuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final PermissionService permissionService;
    private final JwtService jwtService;

    public WebMvcConfig(PermissionService permissionService, JwtService jwtService) {
        this.permissionService = permissionService;
        this.jwtService = jwtService;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new RbacGuardInterceptor(permissionService)).addPathPatterns("/api/**");
        registry.addInterceptor(new GraphQlAuthInterceptor(jwtService)).addPathPatterns("/graphql");
    }
}
