package com.example.tenancy.multitenancy;

/**
 * Tenant = klient systemu. {@code id} przychodzi z requestu ("b"),
 * {@code schema} to schemat ustawiany na jego połączeniu ("tenant_b").
 *
 * <p>Tenant OGÓLNY ({@code global = true}) nie ma własnego schematu z danymi. Jego połączenie jest ustawiane
 * na schemat common, a dane tenantów czyta przez widok reporting.all_orders, bo jego konto bazodanowe
 * ma prawo odczytu schematów wszystkich tenantów.
 */
public record Tenant(String id, String schema, boolean global) {

    /**
     * Konto bazodanowe tenanta. Zwykły tenant ("tenant_b_app") widzi tylko swój schemat i schemat common,
     * tenant ogólny ("tenant_global_app") czyta wszystkie. Konta zakładają migracje (common.sql, tenant.sql),
     * używa ich TenantAccountDataSource.
     */
    public String dbUser() {
        return global ? "tenant_global_app" : schema + "_app";
    }

    /** Tylko w POC hasło = nazwa konta. W prawdziwym systemie pochodzi z sejfu (Vault, sekrety K8s). */
    public String dbPassword() {
        return dbUser();
    }
}
