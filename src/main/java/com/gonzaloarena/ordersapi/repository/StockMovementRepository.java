package com.gonzaloarena.ordersapi.repository;

import com.gonzaloarena.ordersapi.domain.StockMovement;
import com.gonzaloarena.ordersapi.domain.StockMovementType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class StockMovementRepository {
    private static final RowMapper<StockMovement> MOVEMENT_ROW_MAPPER = (rs, rowNum) -> new StockMovement(
            rs.getObject("id", UUID.class),
            rs.getObject("product_id", UUID.class),
            StockMovementType.valueOf(rs.getString("movement_type")),
            rs.getInt("quantity"),
            rs.getString("reason"),
            rs.getObject("order_id", UUID.class),
            rs.getObject("created_at", java.time.OffsetDateTime.class)
    );

    private final JdbcTemplate jdbc;

    public StockMovementRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID create(UUID productId, StockMovementType type, int quantity, String reason, UUID orderId) {
        UUID movementId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO stock_movements (id, product_id, movement_type, quantity, reason, order_id)
                VALUES (?, ?, ?, ?, ?, ?)
                """, movementId, productId, type.name(), quantity, reason, orderId);
        return movementId;
    }

    public Optional<StockMovement> findById(UUID id) {
        return jdbc.query("SELECT * FROM stock_movements WHERE id = ?", MOVEMENT_ROW_MAPPER, id)
                .stream().findFirst();
    }

    public List<StockMovement> findByProductId(UUID productId, int limit, int offset) {
        return jdbc.query("""
                SELECT * FROM stock_movements WHERE product_id = ?
                ORDER BY created_at DESC, id LIMIT ? OFFSET ?
                """, MOVEMENT_ROW_MAPPER, productId, limit, offset);
    }

    public long countByProductId(UUID productId) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM stock_movements WHERE product_id = ?", Long.class, productId);
        return count == null ? 0 : count;
    }
}