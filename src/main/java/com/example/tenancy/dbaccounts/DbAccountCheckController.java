package com.example.tenancy.dbaccounts;

import java.util.List;

import com.example.tenancy.multitenancy.Tenant;
import com.example.tenancy.multitenancy.TenantContext;
import com.example.tenancy.multitenancy.TenantRegistry;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint diagnostyczny: wykonuje serię zapytań NA KONCIE BAZODANOWYM tenanta z nagłówka X-Tenant-Id
 * i dla każdego pokazuje, czy PostgreSQL na nie pozwolił i co zwrócił.
 *
 * <p>Celowo zwykły SQL przez JdbcTemplate, z pełnymi nazwami schematów i bez Hibernate: tu chodzi
 * o to, co baza pozwala zrobić temu kontu, a nie o to, jakie zapytania wygeneruje aplikacja.
 * Każde zapytanie idzie na osobnym połączeniu z puli tenanta, więc błąd jednego nie psuje następnych.
 */
@RestController
class DbAccountCheckController {

    record Check(String name, String sql, boolean allowed, Object result) {
    }

    private final JdbcTemplate jdbc;
    private final TenantRegistry registry;

    DbAccountCheckController(JdbcTemplate jdbc, TenantRegistry registry) {
        this.jdbc = jdbc;
        this.registry = registry;
    }

    @GetMapping("/api/db-accounts/checks")
    List<Check> checks() {
        Tenant me = TenantContext.current().orElseThrow();
        Tenant other = registry.all().stream().filter(tenant -> !tenant.equals(me)).findFirst().orElseThrow();

        return List.of(
                query("who-am-i", "SELECT current_user"),

                // Tabele: własny schemat i common tak, cudzy schemat i reporting nie.
                query("own-schema", "SELECT count(*) FROM %s.orders".formatted(me.schema())),
                query("other-tenant-schema", "SELECT count(*) FROM %s.orders".formatted(other.schema())),
                query("common-table-read", "SELECT count(*) FROM common.product"),
                update("common-table-write", "UPDATE common.product SET price = price WHERE false"),
                query("reporting-schema", "SELECT count(*) FROM reporting.all_orders"),

                // Widoki w common czytające tabele wszystkich tenantów (db/changelog/common-views).
                query("view-definer",
                        "SELECT tenant_id, count(*) AS orders FROM common.all_orders_definer GROUP BY tenant_id ORDER BY tenant_id"),
                query("view-invoker",
                        "SELECT tenant_id, count(*) AS orders FROM common.all_orders_invoker GROUP BY tenant_id ORDER BY tenant_id"),
                query("view-my-orders", "SELECT tenant_id, name FROM common.my_orders ORDER BY name"),
                query("view-aggregate", "SELECT * FROM common.product_sales_total ORDER BY product_code"));
    }

    private Check query(String name, String sql) {
        try {
            return new Check(name, sql, true, jdbc.queryForList(sql));
        } catch (DataAccessException ex) {
            return new Check(name, sql, false, ex.getMostSpecificCause().getMessage());
        }
    }

    private Check update(String name, String sql) {
        try {
            return new Check(name, sql, true, jdbc.update(sql) + " row(s)");
        } catch (DataAccessException ex) {
            return new Check(name, sql, false, ex.getMostSpecificCause().getMessage());
        }
    }
}
