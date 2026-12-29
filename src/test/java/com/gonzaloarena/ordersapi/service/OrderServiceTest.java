package com.gonzaloarena.ordersapi.service;

import com.gonzaloarena.ordersapi.api.CreateOrderRequest;
import com.gonzaloarena.ordersapi.api.OrderLineRequest;
import com.gonzaloarena.ordersapi.domain.CustomerOrder;
import com.gonzaloarena.ordersapi.domain.OrderItem;
import com.gonzaloarena.ordersapi.domain.OrderStatus;
import com.gonzaloarena.ordersapi.domain.Product;
import com.gonzaloarena.ordersapi.domain.StockMovementType;
import com.gonzaloarena.ordersapi.error.ConflictException;
import com.gonzaloarena.ordersapi.repository.OrderRepository;
import com.gonzaloarena.ordersapi.repository.OutboxEventRepository;
import com.gonzaloarena.ordersapi.repository.ProductRepository;
import com.gonzaloarena.ordersapi.repository.StockMovementRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
    @Mock
    private ProductRepository products;
    @Mock
    private OrderRepository orders;
    @Mock
    private StockMovementRepository movements;
    @Mock
    private OutboxEventRepository outbox;
    @InjectMocks
    private OrderService service;

    @Test
    void createCombinesDuplicateLinesAndSnapshotsCurrentPrice() {
        UUID productId = UUID.randomUUID();
        Product product = product(productId, 20, "12.50");
        when(products.findActiveById(productId)).thenReturn(Optional.of(product));
        when(orders.findById(any())).thenAnswer(invocation -> {
            UUID orderId = invocation.getArgument(0);
            return Optional.of(order(orderId, "user-1", OrderStatus.PENDING,
                    List.of(new OrderItem(productId, "Keyboard", 3, new BigDecimal("12.50")))));
        });

        service.create("user-1", new CreateOrderRequest(List.of(
                new OrderLineRequest(productId, 1), new OrderLineRequest(productId, 2))));

        ArgumentCaptor<OrderItem> itemCaptor = ArgumentCaptor.forClass(OrderItem.class);
        verify(orders).addItem(any(), itemCaptor.capture());
        assertEquals(3, itemCaptor.getValue().quantity());
        assertEquals(new BigDecimal("12.50"), itemCaptor.getValue().unitPrice());
        verify(outbox).add(eq("orders.created"), eq("orders.created"), any());
    }

    @Test
    void confirmationChecksEveryProductBeforeChangingAnyStock() {
        UUID orderId = UUID.randomUUID();
        UUID firstProductId = UUID.randomUUID();
        UUID secondProductId = UUID.randomUUID();
        CustomerOrder pending = order(orderId, "user-1", OrderStatus.PENDING, List.of(
                new OrderItem(firstProductId, "First", 2, BigDecimal.ONE),
                new OrderItem(secondProductId, "Second", 1, BigDecimal.ONE)));
        when(orders.lockById(orderId)).thenReturn(Optional.of(pending));
        when(products.lockById(any())).thenAnswer(invocation -> {
            UUID productId = invocation.getArgument(0);
            return product(productId, productId.equals(firstProductId) ? 1 : 5, "1.00");
        });

        assertThrows(ConflictException.class, () -> service.confirm(orderId, "user-1"));

        verify(products, never()).changeStock(any(), anyInt());
        verify(movements, never()).create(any(), any(), anyInt(), any(), any());
        verify(orders, never()).updateStatus(any(), any());
    }

    @Test
    void confirmationDeductsEveryItemAndUpdatesTheOrder() {
        UUID orderId = UUID.randomUUID();
        UUID firstProductId = UUID.randomUUID();
        UUID secondProductId = UUID.randomUUID();
        List<OrderItem> items = List.of(
                new OrderItem(firstProductId, "First", 2, BigDecimal.ONE),
                new OrderItem(secondProductId, "Second", 1, BigDecimal.ONE));
        when(orders.lockById(orderId)).thenReturn(Optional.of(order(orderId, "user-1", OrderStatus.PENDING, items)));
        when(products.lockById(any())).thenAnswer(invocation -> product(invocation.getArgument(0), 5, "1.00"));
        when(products.changeStock(any(), anyInt())).thenReturn(true);
        when(orders.findById(orderId)).thenReturn(Optional.of(order(orderId, "user-1", OrderStatus.CONFIRMED, items)));

        service.confirm(orderId, "user-1");

        verify(products).changeStock(firstProductId, -2);
        verify(products).changeStock(secondProductId, -1);
        verify(movements).create(firstProductId, StockMovementType.OUT, 2, "Order confirmation", orderId);
        verify(movements).create(secondProductId, StockMovementType.OUT, 1, "Order confirmation", orderId);
        verify(orders).updateStatus(orderId, OrderStatus.CONFIRMED);
        verify(outbox).add(eq("orders.confirmed"), eq("orders.confirmed"), any());
    }

    @Test
    void cancellingAConfirmedOrderRestoresStockAndRecordsReturns() {
        UUID orderId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        List<OrderItem> items = List.of(new OrderItem(productId, "Keyboard", 3, BigDecimal.ONE));
        when(orders.lockById(orderId)).thenReturn(Optional.of(order(orderId, "user-1", OrderStatus.CONFIRMED, items)));
        when(products.lockById(productId)).thenReturn(product(productId, 2, "1.00"));
        when(products.changeStock(productId, 3)).thenReturn(true);
        when(orders.findById(orderId)).thenReturn(Optional.of(order(orderId, "user-1", OrderStatus.CANCELLED, items)));

        service.cancel(orderId, "user-1");

        verify(products).changeStock(productId, 3);
        verify(movements).create(productId, StockMovementType.RETURN, 3,
                "Cancellation of confirmed order", orderId);
        verify(orders).updateStatus(orderId, OrderStatus.CANCELLED);
        verify(outbox).add(eq("orders.cancelled"), eq("orders.cancelled"), any());
    }

    @Test
    void anotherCustomerCannotCancelAnOrder() {
        UUID orderId = UUID.randomUUID();
        when(orders.lockById(orderId)).thenReturn(Optional.of(
                order(orderId, "owner", OrderStatus.PENDING, List.of())));

        assertThrows(com.gonzaloarena.ordersapi.error.NotFoundException.class,
                () -> service.cancel(orderId, "someone-else"));

        verify(products, never()).lockById(any());
        verify(orders, never()).updateStatus(any(), any());
    }

    @Test
    void confirmingAnAlreadyConfirmedOrderDoesNotDeductStockAgain() {
        UUID orderId = UUID.randomUUID();
        CustomerOrder confirmed = order(orderId, "user-1", OrderStatus.CONFIRMED,
                List.of(new OrderItem(UUID.randomUUID(), "Keyboard", 1, BigDecimal.ONE)));
        when(orders.lockById(orderId)).thenReturn(Optional.of(confirmed));

        service.confirm(orderId, "user-1");

        verify(products, never()).lockById(any());
        verify(products, never()).changeStock(any(), anyInt());
        verify(orders, never()).updateStatus(any(), any());
    }

    private Product product(UUID id, int stock, String price) {
        return new Product(id, "Keyboard", "", new BigDecimal(price), stock, true, null, null);
    }

    private CustomerOrder order(UUID id, String customerId, OrderStatus status, List<OrderItem> items) {
        OffsetDateTime now = OffsetDateTime.now();
        return new CustomerOrder(id, customerId, status, now, now, items);
    }
}