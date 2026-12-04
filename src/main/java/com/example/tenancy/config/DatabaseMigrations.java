package com.example.tenancy.config;

import java.util.Map;

import javax.sql.DataSource;

import com.example.tenancy.multitenancy.Tenant;
import com.example.tenancy.multitenancy.TenantRegistry;
import liquibase.integration.spring.SpringLiquibase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Uruchamia migracje Liquibase przy starcie aplikacji, zanim serwer HTTP przyjmie pierwszy request.
 *
 * <pre>
 *   1. common     db/changelog/common     - raz;            tenanci mają FK do common.product, więc common idzie pierwszy
 *   2. tenant_*   db/changelog/tenant     - raz na tenanta; ten sam changelog, inny schemat, parametr ${tenant}
 *   3. reporting  db/changelog/reporting  - raz, na końcu;  widok all_orders czyta tabele wszystkich tenantów
 *   4. common     db/changelog/common-views - raz, na końcu; widoki w common, które czytają tabele tenantów
 * </pre>
 *
 * <p>Migracje zawsze idą na koncie właściciela ("poc"): przy starcie nie ma tenanta, więc
 * TenantAccountDataSource daje połączenie właściciela. Konta tenantów nie mają prawa do DDL.
 *
 * <p>Auto-konfiguracja Liquibase w Spring Boot uruchamia changelog raz, dla jednego schematu, dlatego jest
 * wyłączona i zastąpiona tą pętlą. {@code liquibaseSchema = schemat}, więc każdy schemat ma własną tabelę
 * DATABASECHANGELOG: migracja wykonana u tenanta A nie jest uznana za wykonaną u tenanta B,
 * a nowy tenant dostaje przy pierwszym starcie całą historię migracji.
 */
@Component
class DatabaseMigrations implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(DatabaseMigrations.class);

    private final DataSource dataSource;
    private final TenantRegistry registry;

    DatabaseMigrations(DataSource dataSource, TenantRegistry registry) {
        this.dataSource = dataSource;
        this.registry = registry;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        migrate("common", "common", Map.of());

        for (Tenant tenant : registry.all()) {
            migrate("tenant", tenant.schema(), Map.of(
                    "tenant", tenant.id(),
                    "schema", tenant.schema(),
                    "dbUser", tenant.dbUser(),
                    "dbPassword", tenant.dbPassword()));
        }

        migrate("reporting", "reporting", Map.of());
        migrate("common-views", "common", Map.of());
    }

    /**
     * Jedno uruchomienie Liquibase dla jednego schematu.
     * {@code defaultSchema}: tam trafiają obiekty z changesetów (changesety nie podają schematu),
     * {@code liquibaseSchema}: tam Liquibase trzyma DATABASECHANGELOG / DATABASECHANGELOGLOCK.
     */
    private void migrate(String changelogDirectory, String schema, Map<String, String> parameters) throws Exception {
        String changelog = "classpath:db/changelog/%s/master.xml".formatted(changelogDirectory);
        log.info("Migrating schema {} with {}", schema, changelog);
        new JdbcTemplate(dataSource).execute("CREATE SCHEMA IF NOT EXISTS " + schema);

        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setResourceLoader(new DefaultResourceLoader());
        liquibase.setChangeLog(changelog);
        liquibase.setDefaultSchema(schema);
        liquibase.setLiquibaseSchema(schema);
        liquibase.setChangeLogParameters(parameters);
        liquibase.afterPropertiesSet();
    }
}
