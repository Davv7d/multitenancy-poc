package com.example.tenancy.dbaccounts;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.stereotype.Component;

/**
 * Podmienia DataSource utworzony przez Spring Boot (konto właściciela z {@code spring.datasource.*})
 * na {@link TenantAccountDataSource}, który opakowuje go i dokłada pule kont tenantów.
 *
 * <p>Dzięki temu cała reszta aplikacji (Hibernate, JdbcTemplate, Liquibase) dostaje "konto per tenant"
 * bez żadnej zmiany: dalej wstrzykuje zwykły {@code DataSource}. Konfiguracja połączenia zostaje
 * w jednym miejscu, także w testach, gdzie URL podaje Testcontainers.
 */
@Component
class TenantAccountDataSourcePostProcessor implements BeanPostProcessor, DisposableBean {

    private TenantAccountDataSource tenantAccountDataSource;

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (bean instanceof HikariDataSource owner && tenantAccountDataSource == null) {
            tenantAccountDataSource = new TenantAccountDataSource(owner);
            return tenantAccountDataSource;
        }
        return bean;
    }

    // Pulę właściciela zamyka Spring (to jego bean). Pule tenantów powstały tutaj, więc tu są zamykane.
    @Override
    public void destroy() {
        if (tenantAccountDataSource != null) {
            tenantAccountDataSource.closeTenantPools();
        }
    }
}
