package com.example.tenancy.tenant;

import java.util.List;
import java.util.UUID;

import com.example.tenancy.common.ProductRepository;
import com.example.tenancy.tenant.OrderDtos.CreateOrderRequest;
import com.example.tenancy.tenant.OrderDtos.OrderResponse;
import com.example.tenancy.tenant.OrderDtos.UpdateOrderRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Zwykły serwis - celowo bez kodu związanego z tenantami.
 * Tenant jest ustalany wcześniej (interceptor) i używany niżej (Hibernate); tutaj go nie widać.
 */
@Service
class OrderService {

    private final OrderRepository orderRepository;
    private final OrderSearchRepository orderSearchRepository;
    private final ProductRepository productRepository;

    OrderService(OrderRepository orderRepository, OrderSearchRepository orderSearchRepository,
            ProductRepository productRepository) {
        this.orderRepository = orderRepository;
        this.orderSearchRepository = orderSearchRepository;
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    List<OrderResponse> search(OrderSearchCriteria criteria) {
        return orderSearchRepository.search(criteria).stream().map(OrderResponse::from).toList();
    }

    /**
     * INSERT trafia do schematu bieżącego tenanta. Produkt celowo nie jest sprawdzany w Javie:
     * {@code getReferenceById} nie robi SELECT-a, a nieistniejący produkt odrzuci PostgreSQL
     * przez FOREIGN KEY tenant_x.orders -> common.product (HTTP 409). {@code saveAndFlush} wymusza
     * INSERT od razu, żeby błąd wystąpił w tej metodzie.
     */
    @Transactional
    OrderResponse create(CreateOrderRequest request) {
        Order order = orderRepository.saveAndFlush(
                new Order(request.name(), request.quantity(), productRepository.getReferenceById(request.productId())));
        return OrderResponse.from(order);
    }

    /**
     * {@code findById} szuka tylko w schemacie bieżącego tenanta. Tenant B nie zmieni zamówienia tenanta A
     * nawet znając jego id - dostanie 404, bo w tenant_b.orders takiego wiersza nie ma.
     * Zmiana zapisuje się sama przy commicie (dirty checking), do tego samego schematu.
     */
    @Transactional
    OrderResponse update(UUID id, UpdateOrderRequest request) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found: " + id));
        order.update(request.quantity(), request.status());
        return OrderResponse.from(order);
    }
}
