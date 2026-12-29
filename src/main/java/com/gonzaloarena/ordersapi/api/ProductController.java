package com.gonzaloarena.ordersapi.api;

import com.gonzaloarena.ordersapi.domain.Product;
import com.gonzaloarena.ordersapi.service.ProductService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/products")
public class ProductController {
    private final ProductService products;

    public ProductController(ProductService products) {
        this.products = products;
    }

    @GetMapping
    public PageResponse<Product> list(
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return products.list(search, page, size);
    }

    @GetMapping("/{id}")
    public Product get(@PathVariable UUID id) {
        return products.getActive(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Product create(@Valid @RequestBody CreateProductRequest request) {
        return products.create(request);
    }

    @PutMapping("/{id}")
    public Product update(@PathVariable UUID id, @Valid @RequestBody UpdateProductRequest request) {
        return products.update(id, request);
    }

    @PatchMapping("/{id}/status")
    public Product setStatus(@PathVariable UUID id, @Valid @RequestBody ProductStatusRequest request) {
        return products.setActive(id, request.active());
    }

    @PostMapping("/{id}/stock-movements")
    @ResponseStatus(HttpStatus.CREATED)
    public StockMovementResponse addMovement(
            @PathVariable UUID id,
            @Valid @RequestBody StockMovementRequest request
    ) {
        return products.addMovement(id, request);
    }

    @GetMapping("/{id}/stock-movements")
    public PageResponse<StockMovementResponse> listMovements(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return products.listMovements(id, page, size);
    }
}