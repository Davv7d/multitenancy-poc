package com.example.tenancy;

import org.assertj.core.api.ListAssert;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Wariant "osobne konto w bazie na tenanta": co PostgreSQL pozwala zrobić kontu tenanta A.
 * Zapytania wykonuje endpoint /api/db-accounts/checks na połączeniu konta tenant_a_app.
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
    }

    @Test
    void tenantAccountReachesOnlyItsOwnSchemaAndCommon() {
        check("a", "own-schema", "allowed").containsExactly(true);
        check("a", "common-table-read", "allowed").containsExactly(true);

        check("a", "other-tenant-schema", "allowed").containsExactly(false);
        check("a", "common-table-write", "allowed").containsExactly(false);
        check("a", "reporting-schema", "allowed").containsExactly(false);
    }

    @Test
    void ordinaryViewInCommon_runsWithOwnerRights_soTenantSeesRowsOfAllTenants() {
        check("a", "view-definer", "result[*].tenant_id").containsExactly("a", "b", "c", "d");
    }

    @Test
    void securityInvokerView_runsWithTenantRights_soWholeQueryIsRejected() {
        check("a", "view-invoker", "allowed").containsExactly(false);
        check("a", "view-invoker", "result").singleElement().asString().contains("permission denied");
    }

    @Test
    void viewFilteredByCurrentUser_showsEachTenantOnlyItsOwnRows() {
        check("a", "view-my-orders", "result[*].tenant_id").isNotEmpty().containsOnly("a");
        check("b", "view-my-orders", "result[*].tenant_id").isNotEmpty().containsOnly("b");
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
}
