package com.gonzaloarena.ordersapi.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record OrderEvent(
        UUID eventId,
        String eventType,
        UUID orderId,
        String customerId,
        String status,
        OffsetDateTime occurredAt
) {
}