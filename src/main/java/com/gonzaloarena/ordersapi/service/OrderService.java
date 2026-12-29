package com.gonzaloarena.ordersapi.service;

import com.gonzaloarena.ordersapi.api.CreateOrderRequest;
import com.gonzaloarena.ordersapi.api.OrderLineRequest;
import com.gonzaloarena.ordersapi.api.OrderResponse;
import com.gonzaloarena.ordersapi.api.PageResponse;
import com.gonzaloarena.ordersapi.domain.CustomerOrder;
import com.gonzaloarena.ordersapi.domain.OrderEvent;
import com.gonzaloarena.ordersapi.domain.OrderItem;
import com.gonzaloarena.ordersapi.domain.OrderStatus;
import com.gonzaloarena.ordersapi.domain.Product;
import com.gonzaloarena.ordersapi.domain.StockMovementType;
import com.gonzaloarena.ordersapi.error.ApiException;
import com.gonzaloarena.ordersapi.error.ConflictException;
import com.gonzaloarena.ordersapi.error.NotFoundException;
import com.gonzaloarena.ordersapi.repository.OrderRepository;
import com.gonzaloarena.ordersapi.repository.OutboxEventRepository;
import com.gonzaloarena.ordersapi.repository.ProductRepository;
import com.gonzaloarena.ordersapi.repository.StockMovementRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderService {
    private final ProductRepository products;
    private final OrderRepository orders;
    private final StockMovementRepository movements;
    private final OutboxEventRepository outbox;

    public OrderService(ProductRepository products, OrderRepository orders,
                        StockMovementRepository movements, OutboxEventRepository outbox) {
        this.products = products;
        this.orders = orders;
        this.movements = movements;
        this.outbox = outbox;
    }

    @Transactional
    public OrderResponse create(String customerId, CreateOrderRequest request) {
        Map<UUID, Integer> quantities = aggregateItems(request.items());
        List<OrderItem> items = new ArrayList<>();
        for (Map.Entry<UUID, Integer> entry : quantities.entrySet()) {
            Product product = products.findActiveById(entry.getKey())
                    .orElseThrow(() -> new NotFoundException("Active product not found: " + entry.getKey()));
            items.add(new OrderItem(product.id(), product.name(), entry.getValue(), product.price()));
        }

        UUID orderId = UUID.randomUUID();
        orders.create(orderId, customerId);
        items.forEach(item -> orders.addItem(orderId, item));
        CustomerOrder order = orders.findById(orderId).orElseThrow();
        addEvent(order, "orders.created");
        return OrderResponse.from(order);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> list(String customerId, boolean admin, int page, int size) {
        validatePage(page, size);
        int offset = Math.multiplyExact(page, size);
        List<CustomerOrder> results = admin ? orders.findAll(size, offset) : orders.findForCustomer(customerId, size, offset);
        long count = admin ? orders.countAll() : orders.countForCustomer(customerId);
        return PageResponse.of(results.stream().map(OrderResponse::from).toList(), page, size, count);
    }

    @Transactional(readOnly = true)
    public OrderResponse get(UUID id, String customerId, boolean admin) {
        CustomerOrder order = orders.findById(id).orElseThrow(() -> new NotFoundException("Order not found"));
        if (!admin && !order.customerId().equals(customerId)) {
            throw new NotFoundException("Order not found");
        }
        return OrderResponse.from(order);
    }

    @Transactional
    public OrderResponse confirm(UUID id, String customerId) {
        CustomerOrder order = ownedLockedOrder(id, customerId);
        if (isAlreadyConfirmed(order.status())) {
            return OrderResponse.from(order);
        }
        requireStatus(order, OrderStatus.PENDING, "Only pending orders can be confirmed");

        List<Product> lockedProducts = lockProducts(order.items());
        Map<UUID, Product> byId = new LinkedHashMap<>();
        lockedProducts.forEach(product -> byId.put(product.id(), product));
        for (OrderItem item : order.items()) {
            Product product = byId.get(item.productId());
            if (product == null || product.stock() < item.quantity()) {
                throw new ConflictException("Insufficient stock for product " + item.productId());
            }
        }
        for (OrderItem item : order.items()) {
            if (!products.changeStock(item.productId(), -item.quantity())) {
                throw new ConflictException("Insufficient stock for product " + item.productId());
            }
            movements.create(item.productId(), StockMovementType.OUT, item.quantity(), "Order confirmation", order.id());
        }
        orders.updateStatus(order.id(), OrderStatus.CONFIRMED);
        CustomerOrder confirmed = orders.findById(order.id()).orElseThrow();
        addEvent(confirmed, "orders.confirmed");
        return OrderResponse.from(confirmed);
    }

    @Transactional
    public OrderResponse cancel(UUID id, String customerId) {
        CustomerOrder order = ownedLockedOrder(id, customerId);
        if (order.status() != OrderStatus.PENDING && order.status() != OrderStatus.CONFIRMED) {
            throw new ConflictException("Only pending or confirmed orders can be cancelled");
        }
        if (order.status() == OrderStatus.CONFIRMED) {
            List<Product> lockedProducts = lockProducts(order.items());
            if (lockedProducts.size() != order.items().size()) {
                throw new NotFoundException("A product in this order no longer exists");
            }
            for (OrderItem item : order.items()) {
                if (!products.changeStock(item.productId(), item.quantity())) {
                    throw new ConflictException("Could not restore stock for product " + item.productId());
                }
                movements.create(item.productId(), StockMovementType.RETURN, item.quantity(),
                        "Cancellation of confirmed order", order.id());
            }
        }
        orders.updateStatus(order.id(), OrderStatus.CANCELLED);
        CustomerOrder cancelled = orders.findById(order.id()).orElseThrow();
        addEvent(cancelled, "orders.cancelled");
        return OrderResponse.from(cancelled);
    }

    @Transactional
    public OrderResponse ship(UUID id) {
        CustomerOrder order = lockedOrder(id);
        if (order.status() != OrderStatus.CONFIRMED && order.status() != OrderStatus.PAID) {
            throw new ConflictException("Only confirmed or paid orders can be shipped");
        }
        return changeStatus(order, OrderStatus.SHIPPED, "orders.shipped");
    }

    @Transactional
    public OrderResponse deliver(UUID id) {
        CustomerOrder order = lockedOrder(id);
        requireStatus(order, OrderStatus.SHIPPED, "Only shipped orders can be delivered");
        return changeStatus(order, OrderStatus.DELIVERED, "orders.delivered");
    }

    private Map<UUID, Integer> aggregateItems(List<OrderLineRequest> requestedItems) {
        Map<UUID, Integer> quantities = new LinkedHashMap<>();
        try {
            for (OrderLineRequest item : requestedItems) {
                quantities.merge(item.productId(), item.quantity(), Math::addExact);
            }
        } catch (ArithmeticException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Combined quantity is too large");
        }
        return quantities;
    }

    private List<Product> lockProducts(List<OrderItem> items) {
        return items.stream().map(OrderItem::productId).distinct()
                .sorted(Comparator.comparing(UUID::toString))
                .map(products::lockById)
                .toList();
    }

    private CustomerOrder ownedLockedOrder(UUID id, String customerId) {
        CustomerOrder order = lockedOrder(id);
        if (!order.customerId().equals(customerId)) {
            throw new NotFoundException("Order not found");
        }
        return order;
    }

    private CustomerOrder lockedOrder(UUID id) {
        return orders.lockById(id).orElseThrow(() -> new NotFoundException("Order not found"));
    }

    private boolean isAlreadyConfirmed(OrderStatus status) {
        return status == OrderStatus.CONFIRMED || status == OrderStatus.PAID
                || status == OrderStatus.SHIPPED || status == OrderStatus.DELIVERED;
    }

    private void requireStatus(CustomerOrder order, OrderStatus expected, String message) {
        if (order.status() != expected) {
            throw new ConflictException(message);
        }
    }

    private OrderResponse changeStatus(CustomerOrder order, OrderStatus status, String routingKey) {
        orders.updateStatus(order.id(), status);
        CustomerOrder updated = orders.findById(order.id()).orElseThrow();
        addEvent(updated, routingKey);
        return OrderResponse.from(updated);
    }

    private void addEvent(CustomerOrder order, String routingKey) {
        outbox.add(routingKey, routingKey,
                new OrderEvent(UUID.randomUUID(), routingKey, order.id(), order.customerId(),
                        order.status().name(), OffsetDateTime.now()));
    }

    private void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || page > Integer.MAX_VALUE / size) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "page must be non-negative and size must be between 1 and 100");
        }
    }
}