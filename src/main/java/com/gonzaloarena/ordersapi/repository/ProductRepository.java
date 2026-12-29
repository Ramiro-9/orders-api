package com.gonzaloarena.ordersapi.repository;

import com.gonzaloarena.ordersapi.domain.Product;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ProductRepository {
    private static final RowMapper<Product> PRODUCT_ROW_MAPPER = (rs, rowNum) -> new Product(
            rs.getObject("id", UUID.class),
            rs.getString("name"),
            rs.getString("description"),
            rs.getBigDecimal("price"),
            rs.getInt("stock"),
            rs.getBoolean("active"),
            rs.getObject("created_at", java.time.OffsetDateTime.class),
            rs.getObject("updated_at", java.time.OffsetDateTime.class)
    );

    private final JdbcTemplate jdbc;

    public ProductRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Product create(Product product) {
        jdbc.update("""
                INSERT INTO products (id, name, description, price, stock, active)
                VALUES (?, ?, ?, ?, ?, TRUE)
                """, product.id(), product.name(), product.description(), product.price(), product.stock());
        return findById(product.id()).orElseThrow();
    }

    public Optional<Product> findById(UUID id) {
        try {
            return Optional.of(jdbc.queryForObject("SELECT * FROM products WHERE id = ?", PRODUCT_ROW_MAPPER, id));
        } catch (EmptyResultDataAccessException exception) {
            return Optional.empty();
        }
    }

    public Optional<Product> findActiveById(UUID id) {
        try {
            return Optional.of(jdbc.queryForObject("SELECT * FROM products WHERE id = ? AND active = TRUE",
                    PRODUCT_ROW_MAPPER, id));
        } catch (EmptyResultDataAccessException exception) {
            return Optional.empty();
        }
    }

    public Product lockById(UUID id) {
        return jdbc.queryForObject("SELECT * FROM products WHERE id = ? FOR UPDATE", PRODUCT_ROW_MAPPER, id);
    }

    public List<Product> findActive(String search, int limit, int offset) {
        String pattern = "%" + search + "%";
        return jdbc.query("""
                SELECT * FROM products
                WHERE active = TRUE AND (LOWER(name) LIKE LOWER(?) OR LOWER(description) LIKE LOWER(?))
                ORDER BY name, id LIMIT ? OFFSET ?
                """, PRODUCT_ROW_MAPPER, pattern, pattern, limit, offset);
    }

    public long countActive(String search) {
        String pattern = "%" + search + "%";
        Long count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM products
                WHERE active = TRUE AND (LOWER(name) LIKE LOWER(?) OR LOWER(description) LIKE LOWER(?))
                """, Long.class, pattern, pattern);
        return count == null ? 0 : count;
    }

    public Product updateDetails(UUID id, String name, String description, java.math.BigDecimal price) {
        int updated = jdbc.update("""
                UPDATE products SET name = ?, description = ?, price = ?, updated_at = NOW()
                WHERE id = ?
                """, name, description, price, id);
        if (updated == 0) {
            return null;
        }
        return findById(id).orElseThrow();
    }

    public Product updateActive(UUID id, boolean active) {
        int updated = jdbc.update("UPDATE products SET active = ?, updated_at = NOW() WHERE id = ?", active, id);
        if (updated == 0) {
            return null;
        }
        return findById(id).orElseThrow();
    }

    public boolean changeStock(UUID id, int delta) {
        return jdbc.update("""
                UPDATE products SET stock = stock + ?, updated_at = NOW()
                WHERE id = ? AND stock + ? >= 0
                """, delta, id, delta) == 1;
    }
}