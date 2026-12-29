package com.gonzaloarena.ordersapi.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gonzaloarena.ordersapi.domain.OutboxMessage;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class OutboxEventRepository {
    private static final RowMapper<OutboxMessage> EVENT_ROW_MAPPER = (rs, rowNum) -> new OutboxMessage(
            rs.getObject("id", UUID.class), rs.getString("routing_key"), rs.getString("payload")
    );

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public OutboxEventRepository(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public void add(String eventType, String routingKey, Object event) {
        try {
            jdbc.update("""
                    INSERT INTO outbox_events (id, event_type, routing_key, payload)
                    VALUES (?, ?, ?, ?)
                    """, UUID.randomUUID(), eventType, routingKey, objectMapper.writeValueAsString(event));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize outbox event", exception);
        }
    }

    public List<OutboxMessage> lockPending(int limit) {
        return jdbc.query("""
                SELECT id, routing_key, payload FROM outbox_events
                WHERE published_at IS NULL
                ORDER BY created_at, id
                LIMIT ? FOR UPDATE SKIP LOCKED
                """, EVENT_ROW_MAPPER, limit);
    }

    public void markPublished(UUID id) {
        jdbc.update("UPDATE outbox_events SET published_at = NOW() WHERE id = ?", id);
    }
}