package com.example.tenancy.multitenancy;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Wejście tenanta do aplikacji: nagłówek {@code X-Tenant-Id} -> TenantRegistry (whitelista) -> TenantContext.
 *
 * <p>Jedyne miejsce, które wie, jak tenant przychodzi przez HTTP. Inny sposób (subdomena, ścieżka, claim w JWT)
 * oznacza zmianę tylko tutaj; reszta aplikacji się nie zmienia.
 */
@Component
public class TenantInterceptor implements HandlerInterceptor {

    public static final String TENANT_HEADER = "X-Tenant-Id";

    private final TenantRegistry registry;

    public TenantInterceptor(TenantRegistry registry) {
        this.registry = registry;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        TenantContext.set(registry.require(request.getHeader(TENANT_HEADER)));
        return true;
    }

    // Wywoływane zawsze, także po wyjątku: wątek wraca do puli serwera bez tenanta.
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        TenantContext.clear();
    }
}
