package com.example.tenancy.dbaccounts;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.example.tenancy.multitenancy.Tenant;
import com.example.tenancy.multitenancy.TenantContext;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.jdbc.datasource.AbstractDataSource;

/**
 * DataSource, który wybiera KONTO bazodanowe na podstawie tenanta bieżącego requestu.
 *
 * <pre>
 *   request tenanta B        ->  pula konta tenant_b_app       (widzi tylko tenant_b i common)
 *   request tenanta ogólnego ->  pula konta tenant_global_app  (czyta wszystkie schematy, nic nie zapisuje)
 *   brak tenanta             ->  połączenie właściciela "poc"  (start aplikacji, migracje, raporty admina)
 * </pre>
 *
 * <p>Każde konto ma własną pulę połączeń, bo konto wybiera się przy logowaniu do bazy i połączenia
 * nie da się potem "przepiąć" na inne. Pula tenanta powstaje przy jego pierwszym requeście,
 * czyli już po migracjach, które zakładają konta.
 *
 * <p>Podział pracy z Hibernate (HibernateMultiTenancyConfig) się nie zmienia:
 * <ul>
 *   <li>ten DataSource odpowiada za to, KTO pyta bazę (konto, czyli uprawnienia),</li>
 *   <li>Hibernate dalej ustawia na połączeniu, GDZIE są dane ({@code setSchema("tenant_b")}).</li>
 * </ul>
 * Nowość: gdyby aplikacja pomyliła schemat, baza odmówi ("permission denied"), zamiast oddać cudze dane.
 *
 * <p>Koszt: liczba połączeń = liczba tenantów x rozmiar puli. Przy kilku tenantach to nie problem,
 * przy setkach trzeba by użyć jednej puli i {@code SET ROLE} albo PgBouncera.
 */
final class TenantAccountDataSource extends AbstractDataSource {

    private final HikariDataSource owner;
    private final Map<String, HikariDataSource> tenantPools = new ConcurrentHashMap<>();

    TenantAccountDataSource(HikariDataSource owner) {
        this.owner = owner;
    }

    @Override
    public Connection getConnection() throws SQLException {
        Optional<Tenant> tenant = TenantContext.current();
        if (tenant.isEmpty()) {
            return owner.getConnection();
        }
        return tenantPools.computeIfAbsent(tenant.get().dbUser(), dbUser -> createPool(tenant.get())).getConnection();
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        throw new SQLFeatureNotSupportedException("Konto wybiera tenant z requestu, nie wywołujący");
    }

    /** Ta sama baza co właściciel (ten sam URL), inne konto. */
    private HikariDataSource createPool(Tenant tenant) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("pool-" + tenant.dbUser());
        config.setJdbcUrl(owner.getJdbcUrl());
        config.setUsername(tenant.dbUser());
        config.setPassword(tenant.dbPassword());
        config.setMaximumPoolSize(3);
        return new HikariDataSource(config);
    }

    void closeTenantPools() {
        tenantPools.values().forEach(HikariDataSource::close);
        tenantPools.clear();
    }
}
