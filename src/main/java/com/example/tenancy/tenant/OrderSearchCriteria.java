package com.example.tenancy.tenant;

record OrderSearchCriteria(OrderStatus status, String productCode, Integer minQuantity) {
}
