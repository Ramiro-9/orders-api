package com.gonzaloarena.ordersapi.api;

import jakarta.validation.constraints.NotNull;

public record ProductStatusRequest(@NotNull Boolean active) {
}