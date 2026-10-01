package com.example.tenancy.multitenancy;

import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Lista tenantów z application.yaml ({@code poc.tenants}): id -> nazwa schematu.
 * W prawdziwym systemie mogłaby pochodzić z tabeli w bazie - reszta kodu by się nie zmieniła.
 */
@ConfigurationProperties("poc")
public record TenantProperties(Map<String, String> tenants) {
}
