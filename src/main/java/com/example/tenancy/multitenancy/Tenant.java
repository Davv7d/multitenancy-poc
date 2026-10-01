package com.example.tenancy.multitenancy;

/**
 * Tenant = klient systemu. {@code id} przychodzi z requestu ("b"),
 * {@code schema} to miejsce jego danych w bazie ("tenant_b").
 */
public record Tenant(String id, String schema) {
}
