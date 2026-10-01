package com.example.tenancy.multitenancy;

import java.util.Optional;

/**
 * Tenant bieżącego requestu.
 *
 * <p>Trzymany w {@link ThreadLocal}: jeden request = jeden wątek, więc tenant ustawiony w interceptorze jest
 * widoczny w całym kodzie requestu bez przekazywania go parametrem. Czyta go Hibernate
 * (CurrentTenantIdentifierResolver w HibernateMultiTenancyConfig).
 *
 * <p>Konsekwencja: kod poza requestem (job, listener kolejki, {@code @Async}) nie ma tenanta
 * i musi go ustawić sam.
 */
public final class TenantContext {

    private static final ThreadLocal<Tenant> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static Optional<Tenant> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    static void set(Tenant tenant) {
        CURRENT.set(tenant);
    }

    static void clear() {
        CURRENT.remove();
    }
}
