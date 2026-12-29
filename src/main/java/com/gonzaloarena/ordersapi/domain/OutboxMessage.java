package com.gonzaloarena.ordersapi.domain;

import java.util.UUID;

public record OutboxMessage(UUID id, String routingKey, String payload) {
}