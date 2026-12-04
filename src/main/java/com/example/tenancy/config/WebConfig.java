package com.example.tenancy.config;

import com.example.tenancy.multitenancy.OwnSchemaRequiredInterceptor;
import com.example.tenancy.multitenancy.TenantInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Które endpointy działają w imieniu tenanta.
 * {@code /api/orders/**}, {@code /api/all-orders/**}, {@code /api/visible-orders/**} i {@code /api/db-accounts/**}
 * wymagają nagłówka X-Tenant-Id.
 * {@code /api/orders/**} dodatkowo wymaga tenanta z własnym schematem (nie ogólnego).
 * {@code /api/reports/**} celowo bez tenanta: raport admina, działa na koncie właściciela bazy.
 */
@Configuration
class WebConfig implements WebMvcConfigurer {

    private final TenantInterceptor tenantInterceptor;

    private final OwnSchemaRequiredInterceptor ownSchemaRequiredInterceptor;

    WebConfig(TenantInterceptor tenantInterceptor, OwnSchemaRequiredInterceptor ownSchemaRequiredInterceptor) {
        this.tenantInterceptor = tenantInterceptor;
        this.ownSchemaRequiredInterceptor = ownSchemaRequiredInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // Kolejność rejestracji = kolejność wykonania: najpierw ustalenie tenanta, potem sprawdzenie schematu.
        registry.addInterceptor(tenantInterceptor)
                .addPathPatterns("/api/orders/**", "/api/all-orders/**", "/api/visible-orders/**", "/api/db-accounts/**");
        registry.addInterceptor(ownSchemaRequiredInterceptor).addPathPatterns("/api/orders/**");
    }
}
