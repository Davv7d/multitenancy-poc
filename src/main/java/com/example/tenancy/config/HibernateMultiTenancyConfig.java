package com.example.tenancy.config;

import com.example.tenancy.multitenancy.Tenant;
import com.example.tenancy.multitenancy.TenantContext;
import com.example.tenancy.multitenancy.TenantRegistry;
import org.hibernate.cfg.MultiTenancySettings;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.hibernate.context.spi.TenantSchemaMapper;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Serce rozwiązania: uczy Hibernate, że każdy tenant ma swój schemat.
 *
 * <p>Hibernate potrzebuje odpowiedzi na dwa pytania:
 * <ol>
 *   <li><b>KTO</b> jest bieżącym tenantem? - {@link CurrentTenantIdentifierResolver}.
 *       Hibernate pyta o to przy otwieraniu sesji, czyli na starcie transakcji.</li>
 *   <li><b>GDZIE</b> leżą jego dane? - {@link TenantSchemaMapper} (Hibernate 7.1+).
 *       Zamienia id tenanta na nazwę schematu.</li>
 * </ol>
 *
 * <p>Mając te dwie odpowiedzi, Hibernate sam:
 * <pre>
 *   pobiera połączenie z puli  ->  connection.setSchema("tenant_b")
 *   wykonuje SQL               ->  "FROM orders" trafia do tenant_b.orders
 *   oddaje połączenie do puli  ->  connection.setSchema(poprzedni schemat)
 * </pre>
 * Dzięki resetowi przed oddaniem połączenia następny request (innego tenanta) nie dostanie
 * połączenia "ustawionego" na cudzy schemat.
 *
 * <p>Przed Hibernate 7.1 trzeba było napisać własny {@code MultiTenantConnectionProvider}
 * i samemu pilnować ustawiania i resetowania schematu.
 */
@Configuration
class HibernateMultiTenancyConfig {

    /**
     * {@link HibernatePropertiesCustomizer} to sposób Spring Boota na dopisanie własnych ustawień
     * do auto-konfigurowanego Hibernate, bez definiowania całego EntityManagerFactory ręcznie.
     */
    @Bean
    HibernatePropertiesCustomizer multiTenancyCustomizer(TenantRegistry registry) {
        CurrentTenantIdentifierResolver<String> resolver = new CurrentTenantIdentifierResolver<>() {

            /**
             * Tenant z bieżącego wątku (ustawiony przez TenantInterceptor).
             * {@code null} = brak tenanta: połączenie zostaje na domyślnym schemacie, w którym nie ma
             * tabel tenantów, więc zapytanie o {@code orders} kończy się błędem zamiast zwrócić cudze dane.
             */
            @Override
            public String resolveCurrentTenantIdentifier() {
                return TenantContext.current().map(Tenant::id).orElse(null);
            }

            @Override
            public boolean validateExistingCurrentSessions() {
                return true;
            }
        };

        // Nazwa schematu zawsze z rejestru (whitelisty), nigdy bezpośrednio z requestu.
        // Tenant ogólny dostaje schemat common: nie ma w nim tabel tenantów, a ich dane czyta przez widok.
        TenantSchemaMapper<String> schemaMapper = tenantId -> registry.require(tenantId).schema();

        return properties -> {
            properties.put(MultiTenancySettings.MULTI_TENANT_IDENTIFIER_RESOLVER, resolver);
            properties.put(MultiTenancySettings.MULTI_TENANT_SCHEMA_MAPPER, schemaMapper);
        };
    }
}
