package com.example.tenancy.multitenancy;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Whitelista tenantów - jedyne źródło prawdy, jacy tenanci istnieją i gdzie są ich dane.
 *
 * <p><b>Bezpieczeństwo:</b> wartość z requestu (np. nagłówek) służy wyłącznie jako klucz w mapie.
 * Nazwa schematu zawsze pochodzi z konfiguracji, więc {@code X-Tenant-Id: tenant_a; DROP ...}
 * kończy się "Unknown tenant", a nie SQL injection.
 *
 * <p>Oprócz tenantów z własnym schematem jest jeden tenant OGÓLNY ({@link #global()}): bez własnego schematu,
 * z kontem bazodanowym, które czyta dane wszystkich. {@link #find} i {@link #require} go znają,
 * {@link #all()} go NIE zwraca, bo nie ma dla niego ani migracji tenantowych, ani tabel do raportu.
 *
 * <p>Używają go: interceptor HTTP (czy tenant istnieje), Hibernate (id -> schemat),
 * migracje (dla kogo uruchomić changelog) i raport per tenant (po kim iterować).
 */
@Component
public class TenantRegistry {

    // Walidacja przy starcie: nazwa schematu trafia do SQL (CREATE SCHEMA).
    private static final Pattern SAFE_NAME = Pattern.compile("[a-z][a-z0-9_]*");

    /** Schemat ustawiany na połączeniu tenanta ogólnego: nie ma w nim tabel tenantów. */
    private static final String GLOBAL_TENANT_SCHEMA = "common";

    private final Map<String, Tenant> tenants = new TreeMap<>();
    private final Tenant global;

    public TenantRegistry(TenantProperties properties) {
        properties.tenants().forEach((id, schema) -> {
            if (!SAFE_NAME.matcher(id).matches() || !SAFE_NAME.matcher(schema).matches()) {
                throw new IllegalStateException("Invalid tenant configuration: %s -> %s".formatted(id, schema));
            }
            tenants.put(id, new Tenant(id, schema, false));
        });

        String globalId = properties.globalTenant();
        if (globalId == null || !SAFE_NAME.matcher(globalId).matches() || tenants.containsKey(globalId)) {
            throw new IllegalStateException("Invalid global tenant configuration: " + globalId);
        }
        global = new Tenant(globalId, GLOBAL_TENANT_SCHEMA, true);
    }

    public Optional<Tenant> find(String tenantId) {
        if (global.id().equals(tenantId)) {
            return Optional.of(global);
        }
        return Optional.ofNullable(tenantId).map(tenants::get);
    }

    /** Tenant albo {@link UnknownTenantException}, które ApiExceptionHandler zamienia na HTTP 400. */
    public Tenant require(String tenantId) {
        return find(tenantId).orElseThrow(() -> new UnknownTenantException(tenantId));
    }

    /** Tenanci z własnym schematem, bez tenanta ogólnego. */
    public Collection<Tenant> all() {
        return tenants.values();
    }

    public Tenant global() {
        return global;
    }
}
