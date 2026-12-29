package com.gonzaloarena.ordersapi.api;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateProductRequest(
        @NotBlank @Size(max = 160) String name,
        @Size(max = 5000) String description,
        @NotNull @DecimalMin("0.01") BigDecimal price,
        @PositiveOrZero int stock
) {
}