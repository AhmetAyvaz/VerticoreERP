package com.serp.web;

import com.serp.service.PermissionService;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final PermissionService permissionService;

    public WebMvcConfig(PermissionService permissionService) {
        this.permissionService = permissionService;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new RbacGuardInterceptor(permissionService)).addPathPatterns("/api/**");
    }
}
