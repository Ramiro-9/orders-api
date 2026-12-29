package com.gonzaloarena.ordersapi.domain;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record Product(
        UUID id,
        String name,
        String description,
        BigDecimal price,
        int stock,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}