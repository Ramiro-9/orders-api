package com.gonzaloarena.ordersapi.api;

import com.gonzaloarena.ordersapi.domain.CustomerOrder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        String customerId,
        String status,
        List<OrderLineResponse> items,
        BigDecimal total,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static OrderResponse from(CustomerOrder order) {
        List<OrderLineResponse> items = order.items().stream()
                .map(item -> new OrderLineResponse(item.productId(), item.productName(), item.quantity(),
                        item.unitPrice(), item.subtotal()))
                .toList();
        BigDecimal total = items.stream().map(OrderLineResponse::subtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new OrderResponse(order.id(), order.customerId(), order.status().name(), items,
                total, order.createdAt(), order.updatedAt());
    }
}