package com.example.tenancy.config;

import com.example.tenancy.multitenancy.TenantInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Które endpointy działają w imieniu tenanta.
 * {@code /api/orders/**} i {@code /api/db-accounts/**} wymagają nagłówka X-Tenant-Id. {@code /api/reports/**} celowo nie: raport czyta wszystkich tenantów.
 */
@Configuration
class WebConfig implements WebMvcConfigurer {

    private final TenantInterceptor tenantInterceptor;

    WebConfig(TenantInterceptor tenantInterceptor) {
        this.tenantInterceptor = tenantInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(tenantInterceptor).addPathPatterns("/api/orders/**", "/api/db-accounts/**");
    }
}
