package com.gonzaloarena.ordersapi.api;

import com.gonzaloarena.ordersapi.domain.StockMovement;

import java.time.OffsetDateTime;
import java.util.UUID;

public record StockMovementResponse(
        UUID id,
        UUID productId,
        String type,
        int quantity,
        String reason,
        UUID orderId,
        OffsetDateTime createdAt
) {
    public static StockMovementResponse from(StockMovement movement) {
        return new StockMovementResponse(movement.id(), movement.productId(), movement.type().name(),
                movement.quantity(), movement.reason(), movement.orderId(), movement.createdAt());
    }
}