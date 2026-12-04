package com.example.tenancy.reporting;

import java.util.List;

import com.example.tenancy.tenant.OrderStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Zamówienia z wielu tenantów naraz, na dwa sposoby: {@code /api/all-orders} (błąd dla nieuprawnionego)
 * i {@code /api/visible-orders} (odfiltrowane dane).
 *
 * <p>{@code /api/all-orders} to endpoint tenanta ogólnego, z opcjonalnym filtrem. Wymaga nagłówka X-Tenant-Id jak każdy endpoint tenantowy (WebConfig). Dla tenanta ogólnego zwraca dane,
 * dla każdego innego kończy się 403 - odmawia baza, nie kod (patrz {@link AllOrdersQuery}).
 */
@RestController
class AllOrdersController {

    private final AllOrdersQuery allOrdersQuery;
    private final VisibleOrdersQuery visibleOrdersQuery;

    AllOrdersController(AllOrdersQuery allOrdersQuery, VisibleOrdersQuery visibleOrdersQuery) {
        this.allOrdersQuery = allOrdersQuery;
        this.visibleOrdersQuery = visibleOrdersQuery;
    }

    @GetMapping("/api/all-orders")
    List<AllOrdersQuery.Row> search(@RequestParam(required = false) String tenantId,
            @RequestParam(required = false) OrderStatus status) {
        return allOrdersQuery.search(tenantId, status);
    }

    /**
     * To samo pytanie bez błędu dla zwykłego tenanta: widok common.visible_orders filtruje wiersze według
     * uprawnień konta. Tenant A dostaje swoje zamówienia, tenant ogólny wszystkie (patrz {@link VisibleOrdersQuery}).
     */
    @GetMapping("/api/visible-orders")
    List<VisibleOrdersQuery.Row> visible() {
        return visibleOrdersQuery.all();
    }
}
