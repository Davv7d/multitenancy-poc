package com.example.tenancy;

import org.assertj.core.api.ListAssert;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Wariant "osobne konto w bazie na tenanta": co PostgreSQL pozwala zrobić kontu tenanta A (tenant_a_app)
 * i kontu tenanta ogólnego (tenant_global_app). Zapytania wykonuje endpoint /api/db-accounts/checks
 * na połączeniu konta tenanta z nagłówka.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MultiTenancyTest.Postgres.class)
class DbAccountPerTenantTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void requestOfTenantRunsOnItsOwnDatabaseAccount() {
        check("a", "who-am-i", "result[*].current_user").containsExactly("tenant_a_app");
        check("b", "who-am-i", "result[*].current_user").containsExactly("tenant_b_app");
        check("global", "who-am-i", "result[*].current_user").containsExactly("tenant_global_app");
    }

    @Test
    void tenantAccountReachesOnlyItsOwnSchemaAndCommon() {
        check("a", "read-tenant_a", "allowed").containsExactly(true);
        check("a", "write-tenant_a", "allowed").containsExactly(true);
        check("a", "common-table-read", "allowed").containsExactly(true);

        check("a", "read-tenant_b", "allowed").containsExactly(false);
        check("a", "write-tenant_b", "allowed").containsExactly(false);
        check("a", "common-table-write", "allowed").containsExactly(false);
        check("a", "reporting-view", "allowed").containsExactly(false);
    }

    @Test
    void globalAccountReadsAllTenantSchemasButWritesToNone() {
        check("global", "read-tenant_a", "allowed").containsExactly(true);
        check("global", "read-tenant_b", "allowed").containsExactly(true);
        check("global", "read-tenant_c", "allowed").containsExactly(true);
        check("global", "read-tenant_d", "allowed").containsExactly(true);

        check("global", "write-tenant_a", "allowed").containsExactly(false);
        check("global", "common-table-write", "allowed").containsExactly(false);

        check("global", "reporting-view", "result[*].tenant_id").containsExactly("a", "b", "c", "d");
    }

    @Test
    void globalTenantReadsOrdersOfAllTenantsThroughHibernate_ordinaryTenantIsRejectedByDatabase() {
        assertThat(allOrders("global", "")).hasStatusOk().bodyJson()
                .extractingPath("$[*].tenantId").asArray().contains("a", "b", "c", "d");

        assertThat(allOrders("global", "?tenantId=c")).hasStatusOk().bodyJson()
                .extractingPath("$[*].tenantId").asArray().isNotEmpty().containsOnly("c");

        assertThat(allOrders("a", ""))
                .as("konto tenant_a_app nie ma dostępu do schematu reporting")
                .hasStatus(403)
                .bodyJson().extractingPath("$.detail").asString().contains("permission denied");
    }

    @Test
    void globalTenantHasNoSchemaOfItsOwn_soTenantEndpointsRejectIt() {
        assertThat(mvc.get().uri("/api/orders").header("X-Tenant-Id", "global")).hasStatus(403);
    }

    @Test
    void ordinaryViewInCommon_runsWithOwnerRights_soTenantSeesRowsOfAllTenants() {
        check("a", "view-definer", "result[*].tenant_id").containsExactly("a", "b", "c", "d");
    }

    @Test
    void securityInvokerView_runsWithCallerRights_rejectsTenantButServesGlobalAccount() {
        check("a", "view-invoker", "allowed").containsExactly(false);
        check("a", "view-invoker", "result").singleElement().asString().contains("permission denied");

        check("global", "view-invoker", "result[*].tenant_id").containsExactly("a", "b", "c", "d");
    }

    @Test
    void viewFilteredByCurrentUser_showsEachTenantOnlyItsOwnRows() {
        check("a", "view-my-orders", "result[*].tenant_id").isNotEmpty().containsOnly("a");
        check("b", "view-my-orders", "result[*].tenant_id").isNotEmpty().containsOnly("b");
    }

    @Test
    void viewFilteredByTablePrivileges_returnsRowsTheAccountMayReadInsteadOfFailing() {
        check("a", "view-visible", "result[*].tenant_id").containsExactly("a");
        check("b", "view-visible", "result[*].tenant_id").containsExactly("b");
        check("global", "view-visible", "result[*].tenant_id").containsExactly("a", "b", "c", "d");
    }

    @Test
    void sameJpaQueryOnFilteringView_returnsDifferentRowsPerDatabaseAccount() {
        assertThat(visibleOrders("a")).hasStatusOk().bodyJson()
                .extractingPath("$[*].tenantId").asArray().isNotEmpty().containsOnly("a");

        assertThat(visibleOrders("global")).hasStatusOk().bodyJson()
                .extractingPath("$[*].tenantId").asArray().contains("a", "b", "c", "d");
    }

    @Test
    void aggregateView_givesTenantTotalsOverAllTenantsWithoutAccessToTheirRows() {
        check("a", "view-aggregate", "allowed").containsExactly(true);
        check("a", "view-aggregate", "result[*].product_code").contains("P001", "P002", "P003", "P004");
    }

    /** Wybrane pole wyniku jednego sprawdzenia, np. check("a", "view-definer", "allowed"). */
    private ListAssert<Object> check(String tenant, String name, String field) {
        return assertThat(mvc.get().uri("/api/db-accounts/checks").header("X-Tenant-Id", tenant))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$[?(@.name == '%s')].%s".formatted(name, field))
                .asArray();
    }

    private MvcTestResult visibleOrders(String tenant) {
        return mvc.get().uri("/api/visible-orders").header("X-Tenant-Id", tenant).exchange();
    }

    private MvcTestResult allOrders(String tenant, String query) {
        return mvc.get().uri("/api/all-orders" + query).header("X-Tenant-Id", tenant).exchange();
    }
}
