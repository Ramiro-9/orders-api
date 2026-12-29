package com.gonzaloarena.ordersapi.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record StockMovement(
        UUID id,
        UUID productId,
        StockMovementType type,
        int quantity,
        String reason,
        UUID orderId,
        OffsetDateTime createdAt
) {
}