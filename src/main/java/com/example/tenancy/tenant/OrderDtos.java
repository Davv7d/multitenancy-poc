package com.example.tenancy.tenant;

import java.util.UUID;

final class OrderDtos {

    private OrderDtos() {
    }

    record CreateOrderRequest(String name, UUID productId, int quantity) {
    }

    record UpdateOrderRequest(int quantity, OrderStatus status) {
    }

    record OrderResponse(UUID id, String name, int quantity, OrderStatus status, String productCode, String productName) {

        static OrderResponse from(Order order) {
            return new OrderResponse(order.getId(), order.getName(), order.getQuantity(), order.getStatus(),
                    order.getProduct().getCode(), order.getProduct().getName());
        }
    }
}
