package com.gonzaloarena.ordersapi.service;

import com.gonzaloarena.ordersapi.api.CreateProductRequest;
import com.gonzaloarena.ordersapi.api.PageResponse;
import com.gonzaloarena.ordersapi.api.StockMovementRequest;
import com.gonzaloarena.ordersapi.api.StockMovementResponse;
import com.gonzaloarena.ordersapi.api.UpdateProductRequest;
import com.gonzaloarena.ordersapi.domain.Product;
import com.gonzaloarena.ordersapi.domain.StockMovementType;
import com.gonzaloarena.ordersapi.error.ApiException;
import com.gonzaloarena.ordersapi.error.ConflictException;
import com.gonzaloarena.ordersapi.error.NotFoundException;
import com.gonzaloarena.ordersapi.repository.ProductRepository;
import com.gonzaloarena.ordersapi.repository.StockMovementRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ProductService {
    private final ProductRepository products;
    private final StockMovementRepository movements;

    public ProductService(ProductRepository products, StockMovementRepository movements) {
        this.products = products;
        this.movements = movements;
    }

    public PageResponse<Product> list(String search, int page, int size) {
        validatePage(page, size);
        String term = search == null ? "" : search.trim();
        int offset = Math.multiplyExact(page, size);
        return PageResponse.of(products.findActive(term, size, offset), page, size, products.countActive(term));
    }

    public Product getActive(UUID id) {
        return products.findActiveById(id).orElseThrow(() -> new NotFoundException("Product not found"));
    }

    @Transactional
    public Product create(CreateProductRequest request) {
        Product product = new Product(UUID.randomUUID(), request.name().trim(),
                request.description() == null ? "" : request.description().trim(), request.price(),
                request.stock(), true, null, null);
        Product created = products.create(product);
        if (created.stock() > 0) {
            movements.create(created.id(), StockMovementType.IN, created.stock(), "Initial stock", null);
        }
        return created;
    }

    @Transactional
    public Product update(UUID id, UpdateProductRequest request) {
        Product updated = products.updateDetails(id, request.name().trim(),
                request.description() == null ? "" : request.description().trim(), request.price());
        if (updated == null) {
            throw new NotFoundException("Product not found");
        }
        return updated;
    }

    @Transactional
    public Product setActive(UUID id, boolean active) {
        Product updated = products.updateActive(id, active);
        if (updated == null) {
            throw new NotFoundException("Product not found");
        }
        return updated;
    }

    @Transactional
    public StockMovementResponse addMovement(UUID productId, StockMovementRequest request) {
        Product product = lockProduct(productId);
        if (request.type() == StockMovementType.RETURN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RETURN movements are created only when cancelling a confirmed order");
        }
        int delta = request.type() == StockMovementType.IN ? request.quantity() : -request.quantity();
        if (!products.changeStock(product.id(), delta)) {
            throw new ConflictException("Insufficient stock for this movement");
        }
        UUID movementId = movements.create(product.id(), request.type(), request.quantity(), request.reason().trim(), null);
        return movements.findById(movementId).map(StockMovementResponse::from).orElseThrow();
    }

    @Transactional(readOnly = true)
    public PageResponse<StockMovementResponse> listMovements(UUID productId, int page, int size) {
        validatePage(page, size);
        if (products.findById(productId).isEmpty()) {
            throw new NotFoundException("Product not found");
        }
        int offset = Math.multiplyExact(page, size);
        return PageResponse.of(movements.findByProductId(productId, size, offset).stream()
                        .map(StockMovementResponse::from).toList(), page, size,
                movements.countByProductId(productId));
    }

    private Product lockProduct(UUID id) {
        try {
            return products.lockById(id);
        } catch (org.springframework.dao.EmptyResultDataAccessException exception) {
            throw new NotFoundException("Product not found");
        }
    }

    private void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || page > Integer.MAX_VALUE / size) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "page must be non-negative and size must be between 1 and 100");
        }
    }
}