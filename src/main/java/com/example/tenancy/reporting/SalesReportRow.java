package com.example.tenancy.reporting;

import java.math.BigDecimal;

public record SalesReportRow(String tenantId, String productCode, Long orders, Long items, BigDecimal revenue) {
}
