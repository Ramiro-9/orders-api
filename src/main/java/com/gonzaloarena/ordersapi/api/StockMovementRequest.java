package com.gonzaloarena.ordersapi.api;

import com.gonzaloarena.ordersapi.domain.StockMovementType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record StockMovementRequest(
        @NotNull StockMovementType type,
        @Positive int quantity,
        @NotBlank @Size(max = 300) String reason
) {
}