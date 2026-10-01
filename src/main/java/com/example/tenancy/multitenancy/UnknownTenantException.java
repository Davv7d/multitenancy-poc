package com.example.tenancy.multitenancy;

public class UnknownTenantException extends RuntimeException {

    public UnknownTenantException(String tenantId) {
        super(tenantId == null ? "Missing X-Tenant-Id header" : "Unknown tenant: " + tenantId);
    }
}
