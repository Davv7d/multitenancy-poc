package com.example.tenancy.multitenancy;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Dla endpointów, które pracują na tabelach we WŁASNYM schemacie tenanta (/api/orders).
 * Tenant ogólny takiego schematu nie ma, więc dostaje czytelne 403 zamiast błędu
 * "relation orders does not exist" z bazy. Działa po {@link TenantInterceptor}.
 */
@Component
public class OwnSchemaRequiredInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (TenantContext.current().filter(Tenant::global).isPresent()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Global tenant has no schema of its own; use /api/all-orders");
        }
        return true;
    }
}
