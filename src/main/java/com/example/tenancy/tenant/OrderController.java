package com.example.tenancy.tenant;

import java.util.List;
import java.util.UUID;

import com.example.tenancy.tenant.OrderDtos.CreateOrderRequest;
import com.example.tenancy.tenant.OrderDtos.OrderResponse;
import com.example.tenancy.tenant.OrderDtos.UpdateOrderRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operacje na danych tenanta. Każdy request wymaga nagłówka X-Tenant-Id (WebConfig),
 * ale controller go nie czyta - nie musi.
 */
@RestController
class OrderController {

    private final OrderService orderService;

    OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping("/api/orders")
    @ResponseStatus(HttpStatus.CREATED)
    OrderResponse create(@RequestBody CreateOrderRequest request) {
        return orderService.create(request);
    }

    @PutMapping("/api/orders/{id}")
    OrderResponse update(@PathVariable UUID id, @RequestBody UpdateOrderRequest request) {
        return orderService.update(id, request);
    }

    @GetMapping("/api/orders")
    List<OrderResponse> search(OrderSearchCriteria criteria) {
        return orderService.search(criteria);
    }
}
