package com.example.tenancy.config;

import java.util.HashMap;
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
 *   1. common     common.sql        - raz;            tenanci mają FK do common.product, więc common idzie pierwszy
 *   2. tenant_*   tenant.sql        - raz na tenanta; ten sam changelog, inny schemat i parametry
 *   3. reporting  reporting.sql     - raz;            widok all_orders czyta tabele wszystkich tenantów
 *   4. common     common-views.sql  - raz, na końcu;  widoki w common, które czytają tabele tenantów
 * </pre>
 * Changelogi (db/changelog/*.sql) są w formacie "Liquibase formatted SQL": zwykły SQL z komentarzami
 * {@code --changeset autor:id}. Parametry {@code ${...}} podstawia Liquibase z mapy przekazanej niżej.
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
        // Konto tenanta ogólnego: zakładane w common.sql, uprawnienia dostaje w tenant.sql i reporting.sql.
        Map<String, String> global = Map.of(
                "globalDbUser", registry.global().dbUser(),
                "globalDbPassword", registry.global().dbPassword());

        migrate("common", "common", global);

        for (Tenant tenant : registry.all()) {
            Map<String, String> parameters = new HashMap<>(global);
            parameters.put("tenant", tenant.id());
            parameters.put("schema", tenant.schema());
            parameters.put("dbUser", tenant.dbUser());
            parameters.put("dbPassword", tenant.dbPassword());
            migrate("tenant", tenant.schema(), parameters);
        }

        migrate("reporting", "reporting", global);
        migrate("common-views", "common", global);
    }

    /**
     * Jedno uruchomienie Liquibase dla jednego schematu.
     * {@code defaultSchema}: schemat domyślny podczas migracji (changesety i tak podają schemat jawnie),
     * {@code liquibaseSchema}: tam Liquibase trzyma DATABASECHANGELOG / DATABASECHANGELOGLOCK.
     */
    private void migrate(String changelogName, String schema, Map<String, String> parameters) throws Exception {
        String changelog = "classpath:db/changelog/%s.sql".formatted(changelogName);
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
