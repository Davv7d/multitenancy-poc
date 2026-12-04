package com.example.tenancy.reporting;

import java.util.List;

import com.example.tenancy.tenant.OrderStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint tenanta ogólnego: zamówienia wszystkich tenantów, z opcjonalnym filtrem.
 * Wymaga nagłówka X-Tenant-Id jak każdy endpoint tenantowy (WebConfig). Dla tenanta ogólnego zwraca dane,
 * dla każdego innego kończy się 403 - odmawia baza, nie kod (patrz {@link AllOrdersQuery}).
 */
@RestController
class AllOrdersController {

    private final AllOrdersQuery allOrdersQuery;

    AllOrdersController(AllOrdersQuery allOrdersQuery) {
        this.allOrdersQuery = allOrdersQuery;
    }

    @GetMapping("/api/all-orders")
    List<AllOrdersQuery.Row> search(@RequestParam(required = false) String tenantId,
            @RequestParam(required = false) OrderStatus status) {
        return allOrdersQuery.search(tenantId, status);
    }
}
