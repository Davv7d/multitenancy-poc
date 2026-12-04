package com.example.tenancy.multitenancy;

/**
 * Tenant = klient systemu. {@code id} przychodzi z requestu ("b"),
 * {@code schema} to miejsce jego danych w bazie ("tenant_b").
 */
public record Tenant(String id, String schema) {

    /**
     * Konto bazodanowe tenanta ("tenant_b_app"): widzi tylko schemat tego tenanta i schemat common.
     * Zakłada je migracja db/changelog/tenant/03-db-account.xml, używa TenantAccountDataSource.
     */
    public String dbUser() {
        return schema + "_app";
    }

    /** Tylko w POC hasło = nazwa konta. W prawdziwym systemie pochodzi z sejfu (Vault, sekrety K8s). */
    public String dbPassword() {
        return dbUser();
    }
}
