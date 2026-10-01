package com.example.tenancy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Po jednym teście na każdy przypadek z README. Prawdziwy PostgreSQL (Testcontainers), te same migracje co w aplikacji.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MultiTenancyTest.Postgres.class)
class MultiTenancyTest {

    private static final String COFFEE = "00000000-0000-0000-0000-000000000003";
    private static final String MISSING_PRODUCT = "99999999-9999-9999-9999-999999999999";

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void create_savesOrderInSchemaOfTenantFromHeader() {
        assertThat(post("b", """
                {"name": "B3 created", "productId": "%s", "quantity": 3}
                """.formatted(COFFEE))).hasStatus(201);

        assertThat(orderNames("tenant_b")).contains("B3 created");
        assertThat(orderNames("tenant_a")).doesNotContain("B3 created");

        assertThat(post("b", """
                {"name": "B4 broken", "productId": "%s", "quantity": 1}
                """.formatted(MISSING_PRODUCT)))
                .as("FOREIGN KEY tenant_b.orders -> common.product pilnuje PostgreSQL")
                .hasStatus(409)
                .bodyJson().extractingPath("$.detail").asString().contains("fk_orders_product");
    }

    @Test
    void update_changesOnlyOrderOfCurrentTenant() {
        String orderOfA = jdbc.queryForObject("SELECT id::text FROM tenant_a.orders WHERE name = 'A3 books'", String.class);
        String body = """
                {"quantity": 12, "status": "SHIPPED"}
                """;

        assertThat(put("b", orderOfA, body)).as("B nie widzi zamówienia A, nawet znając jego id").hasStatus(404);
        assertThat(statusInSchema("tenant_a", orderOfA)).isEqualTo("NEW");

        assertThat(put("a", orderOfA, body)).hasStatusOk();
        assertThat(statusInSchema("tenant_a", orderOfA)).isEqualTo("SHIPPED");
    }

    @Test
    void getWithCriteria_returnsOnlyRowsOfCurrentTenantJoinedWithCommonProducts() {
        assertThat(get("a", "status=PAID")).hasStatusOk().bodyJson()
                .extractingPath("$[*].name").asArray().containsExactly("A1 laptops", "A2 coffee");

        assertThat(get("b", "status=PAID")).hasStatusOk().bodyJson()
                .extractingPath("$[*].name").asArray().containsExactly("B1 tablets");

        assertThat(get("a", "productCode=P003&minQuantity=10")).hasStatusOk().bodyJson()
                .extractingPath("$[*].productName").asArray().containsExactly("Coffee");
    }

    @Test
    void crossTenantReport_viewAndSessionPerTenantReturnTheSameRows() throws Exception {
        String viaView = report("view");
        String viaSessionPerTenant = report("per-tenant");

        assertThat(viaSessionPerTenant).isEqualTo(viaView);
        assertThat(mvc.get().uri("/api/reports/sales/view")).bodyJson()
                .extractingPath("$[*].tenantId").asArray().contains("a", "b", "c", "d");
        assertThat(mvc.get().uri("/api/reports/sales/view")).bodyJson()
                .extractingPath("$[?(@.tenantId == 'c' && @.productCode == 'P002')].items").asArray().containsExactly(25);
    }

    private MvcTestResult post(String tenant, String body) {
        return mvc.post().uri("/api/orders").header("X-Tenant-Id", tenant)
                .contentType("application/json").content(body).exchange();
    }

    private MvcTestResult put(String tenant, String id, String body) {
        return mvc.put().uri("/api/orders/" + id).header("X-Tenant-Id", tenant)
                .contentType("application/json").content(body).exchange();
    }

    private MvcTestResult get(String tenant, String query) {
        return mvc.get().uri("/api/orders?" + query).header("X-Tenant-Id", tenant).exchange();
    }

    private String report(String variant) throws Exception {
        MvcTestResult result = mvc.get().uri("/api/reports/sales/" + variant).exchange();
        assertThat(result).hasStatusOk();
        return result.getResponse().getContentAsString();
    }

    private List<String> orderNames(String schema) {
        return jdbc.queryForList("SELECT name FROM " + schema + ".orders", String.class);
    }

    private String statusInSchema(String schema, String id) {
        return jdbc.queryForObject("SELECT status FROM " + schema + ".orders WHERE id = ?::uuid", String.class, id);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Postgres {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:18-alpine");
        }
    }
}
