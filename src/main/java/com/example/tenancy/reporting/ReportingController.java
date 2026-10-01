package com.example.tenancy.reporting;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Ten sam raport (sprzedaż per tenant i produkt) zrobiony na dwa sposoby, do porównania.
 * Celowo bez nagłówka X-Tenant-Id: raport czyta wszystkich tenantów. W prawdziwym systemie tylko dla admina.
 */
@RestController
class ReportingController {

    private final ViewSalesReport viewSalesReport;
    private final PerTenantSalesReport perTenantSalesReport;

    ReportingController(ViewSalesReport viewSalesReport, PerTenantSalesReport perTenantSalesReport) {
        this.viewSalesReport = viewSalesReport;
        this.perTenantSalesReport = perTenantSalesReport;
    }

    @GetMapping("/api/reports/sales/view")
    List<SalesReportRow> viaView() {
        return viewSalesReport.generate();
    }

    @GetMapping("/api/reports/sales/per-tenant")
    List<SalesReportRow> viaSessionPerTenant() {
        return perTenantSalesReport.generate();
    }
}
