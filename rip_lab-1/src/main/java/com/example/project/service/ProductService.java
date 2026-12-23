package com.example.project.service;

import com.example.project.dto.request.CreateProductRequest;
import com.example.project.dto.request.UpdateProductRequest;
import com.example.project.dto.response.ProductResponse;
import com.example.project.entity.GroceryProduct;
import com.example.project.exception.BusinessConflictException;
import com.example.project.exception.ResourceNotFoundException;
import com.example.project.repository.InventoryRepository;
import com.example.project.repository.ProductRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final InventoryService inventoryService;
    private final OrderService orderService;

    public ProductService(
            ProductRepository productRepository,
            InventoryRepository inventoryRepository,
            InventoryService inventoryService,
            OrderService orderService
    ) {
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
        this.inventoryService = inventoryService;
        this.orderService = orderService;
    }

    public ProductResponse createProduct(CreateProductRequest request) {
        GroceryProduct product = new GroceryProduct(
                null,
                request.name().trim(),
                request.description(),
                request.category().trim(),
                request.unit().trim(),
                request.price()
        );
        return toResponse(productRepository.save(product));
    }

    public List<ProductResponse> getAllProducts(String category) {
        List<GroceryProduct> products = category == null || category.isBlank()
                ? productRepository.findAll()
                : productRepository.findByCategory(category.trim());
        return products.stream().map(this::toResponse).toList();
    }

    public ProductResponse getProductById(Long id) {
        return toResponse(findProduct(id));
    }

    public ProductResponse updateProduct(Long id, UpdateProductRequest request) {
        synchronized (inventoryService) {
            findProduct(id);
            GroceryProduct updated = new GroceryProduct(
                    id,
                    request.name().trim(),
                    request.description(),
                    request.category().trim(),
                    request.unit().trim(),
                    request.price()
            );
            return toResponse(productRepository.save(updated));
        }
    }

    public void deleteProduct(Long id) {
        synchronized (inventoryService) {
            findProduct(id);
            if (inventoryService.getAvailableQuantity(id).compareTo(BigDecimal.ZERO) > 0) {
                throw new BusinessConflictException("Cannot delete a product that has stock in inventory");
            }
            if (orderService.hasOutstandingStock(id)) {
                throw new BusinessConflictException("Cannot delete a product in an order that can still be cancelled");
            }
            inventoryRepository.deleteByProductId(id);
            productRepository.deleteById(id);
        }
    }

    private GroceryProduct findProduct(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product " + id + " was not found"));
    }

    private ProductResponse toResponse(GroceryProduct product) {
        return new ProductResponse(
                product.id(),
                product.name(),
                product.description(),
                product.category(),
                product.unit(),
                product.price()
        );
    }
}
