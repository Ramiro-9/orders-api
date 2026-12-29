package com.gonzaloarena.ordersapi.domain;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record CustomerOrder(
        UUID id,
        String customerId,
        OrderStatus status,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        List<OrderItem> items
) {
}