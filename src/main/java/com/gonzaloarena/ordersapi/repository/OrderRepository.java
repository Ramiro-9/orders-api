package com.gonzaloarena.ordersapi.repository;

import com.gonzaloarena.ordersapi.domain.CustomerOrder;
import com.gonzaloarena.ordersapi.domain.OrderItem;
import com.gonzaloarena.ordersapi.domain.OrderStatus;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class OrderRepository {
    private static final RowMapper<CustomerOrder> ORDER_ROW_MAPPER = (rs, rowNum) -> new CustomerOrder(
            rs.getObject("id", UUID.class),
            rs.getString("customer_id"),
            OrderStatus.valueOf(rs.getString("status")),
            rs.getObject("created_at", java.time.OffsetDateTime.class),
            rs.getObject("updated_at", java.time.OffsetDateTime.class),
            List.of()
    );
    private static final RowMapper<OrderItem> ITEM_ROW_MAPPER = (rs, rowNum) -> new OrderItem(
            rs.getObject("product_id", UUID.class), rs.getString("product_name"),
            rs.getInt("quantity"), rs.getBigDecimal("unit_price")
    );

    private final JdbcTemplate jdbc;

    public OrderRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void create(UUID id, String customerId) {
        jdbc.update("INSERT INTO customer_orders (id, customer_id, status) VALUES (?, ?, 'PENDING')", id, customerId);
    }

    public void addItem(UUID orderId, OrderItem item) {
        jdbc.update("""
                INSERT INTO order_items (id, order_id, product_id, product_name, quantity, unit_price)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), orderId, item.productId(), item.productName(), item.quantity(), item.unitPrice());
    }

    public Optional<CustomerOrder> findById(UUID id) {
        try {
            return Optional.of(withItems(jdbc.queryForObject("SELECT * FROM customer_orders WHERE id = ?",
                    ORDER_ROW_MAPPER, id)));
        } catch (EmptyResultDataAccessException exception) {
            return Optional.empty();
        }
    }

    public Optional<CustomerOrder> lockById(UUID id) {
        try {
            return Optional.of(withItems(jdbc.queryForObject("SELECT * FROM customer_orders WHERE id = ? FOR UPDATE",
                    ORDER_ROW_MAPPER, id)));
        } catch (EmptyResultDataAccessException exception) {
            return Optional.empty();
        }
    }

    public List<CustomerOrder> findForCustomer(String customerId, int limit, int offset) {
        List<CustomerOrder> orders = jdbc.query("""
                SELECT * FROM customer_orders WHERE customer_id = ?
                ORDER BY created_at DESC, id LIMIT ? OFFSET ?
                """, ORDER_ROW_MAPPER, customerId, limit, offset);
        return withItems(orders);
    }

    public List<CustomerOrder> findAll(int limit, int offset) {
        List<CustomerOrder> orders = jdbc.query("""
                SELECT * FROM customer_orders ORDER BY created_at DESC, id LIMIT ? OFFSET ?
                """, ORDER_ROW_MAPPER, limit, offset);
        return withItems(orders);
    }

    public long countForCustomer(String customerId) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM customer_orders WHERE customer_id = ?", Long.class, customerId);
        return count == null ? 0 : count;
    }

    public long countAll() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM customer_orders", Long.class);
        return count == null ? 0 : count;
    }

    public void updateStatus(UUID id, OrderStatus status) {
        jdbc.update("UPDATE customer_orders SET status = ?, updated_at = NOW() WHERE id = ?", status.name(), id);
    }

    private CustomerOrder withItems(CustomerOrder order) {
        return new CustomerOrder(order.id(), order.customerId(), order.status(), order.createdAt(), order.updatedAt(),
                jdbc.query("SELECT * FROM order_items WHERE order_id = ? ORDER BY product_name, product_id",
                        ITEM_ROW_MAPPER, order.id()));
    }

    private List<CustomerOrder> withItems(List<CustomerOrder> orders) {
        List<CustomerOrder> result = new ArrayList<>(orders.size());
        for (CustomerOrder order : orders) {
            result.add(withItems(order));
        }
        return result;
    }
}