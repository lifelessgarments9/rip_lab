package com.example.project.service;

import com.example.project.dto.request.AddCartItemRequest;
import com.example.project.dto.request.CreateCartRequest;
import com.example.project.dto.request.UpdateCartItemRequest;
import com.example.project.dto.response.CartItemResponse;
import com.example.project.dto.response.CartResponse;
import com.example.project.entity.CartItem;
import com.example.project.entity.CartStatus;
import com.example.project.entity.GroceryProduct;
import com.example.project.entity.ShoppingCart;
import com.example.project.exception.BusinessConflictException;
import com.example.project.exception.ResourceNotFoundException;
import com.example.project.repository.CartItemRepository;
import com.example.project.repository.CartRepository;
import com.example.project.repository.ProductRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class CartService {

    private final CartRepository cartRepository;
    private final CartItemRepository itemRepository;
    private final ProductRepository productRepository;
    private final InventoryService inventoryService;
    private final Map<Long, CartResponse> checkedOutCarts = new HashMap<>();

    public CartService(
            CartRepository cartRepository,
            CartItemRepository itemRepository,
            ProductRepository productRepository,
            InventoryService inventoryService
    ) {
        this.cartRepository = cartRepository;
        this.itemRepository = itemRepository;
        this.productRepository = productRepository;
        this.inventoryService = inventoryService;
    }

    public CartResponse createCart(CreateCartRequest request) {
        ShoppingCart cart = cartRepository.save(
                new ShoppingCart(null, request.customerId(), LocalDateTime.now(), CartStatus.ACTIVE)
        );
        return new CartResponse(
                cart.id(), cart.customerId(), cart.createdAt(), cart.status(), List.of(), BigDecimal.ZERO
        );
    }

    public CartResponse getCart(Long id) {
        synchronized (inventoryService) {
            CartResponse snapshot = checkedOutCarts.get(id);
            return snapshot == null ? toResponse(findCart(id)) : snapshot;
        }
    }

    public CartItemResponse addItem(Long cartId, AddCartItemRequest request) {
        synchronized (inventoryService) {
            requireActiveCart(cartId);
            GroceryProduct product = findProduct(request.productId());
            CartItem existing = itemRepository.findByCartIdAndProductId(cartId, product.id())
                    .orElse(new CartItem(null, cartId, product.id(), BigDecimal.ZERO));
            CartItem saved = itemRepository.save(
                    new CartItem(existing.id(), cartId, product.id(), existing.quantity().add(request.quantity()))
            );
            return toItemResponse(saved, product.price());
        }
    }

    public CartItemResponse updateItem(Long cartId, Long itemId, UpdateCartItemRequest request) {
        synchronized (inventoryService) {
            requireActiveCart(cartId);
            CartItem item = findItem(cartId, itemId);
            GroceryProduct product = findProduct(item.productId());
            CartItem saved = itemRepository.save(new CartItem(itemId, cartId, product.id(), request.quantity()));
            return toItemResponse(saved, product.price());
        }
    }

    public void removeItem(Long cartId, Long itemId) {
        synchronized (inventoryService) {
            requireActiveCart(cartId);
            itemRepository.deleteById(findItem(cartId, itemId).id());
        }
    }

    public BigDecimal calculateTotal(Long cartId) {
        return getCart(cartId).totalPrice();
    }

    public CartResponse validateCart(Long cartId) {
        synchronized (inventoryService) {
            CartResponse cart = toResponse(requireActiveCart(cartId));
            if (cart.items().isEmpty()) {
                throw new BusinessConflictException("Cannot check out an empty cart");
            }
            for (CartItemResponse item : cart.items()) {
                if (!inventoryService.isAvailable(item.productId(), item.quantity())) {
                    throw new BusinessConflictException("Insufficient stock for product " + item.productId());
                }
            }
            return cart;
        }
    }

    // Called by checkout while holding the inventory monitor.
    void closeCart(CartResponse cart) {
        ShoppingCart closed = cartRepository.save(
                new ShoppingCart(cart.id(), cart.customerId(), cart.createdAt(), CartStatus.CHECKED_OUT)
        );
        checkedOutCarts.put(closed.id(), new CartResponse(
                closed.id(), closed.customerId(), closed.createdAt(), closed.status(), cart.items(), cart.totalPrice()
        ));
    }

    private ShoppingCart requireActiveCart(Long id) {
        ShoppingCart cart = findCart(id);
        if (cart.status() != CartStatus.ACTIVE) {
            throw new BusinessConflictException("Cart " + id + " has already been checked out");
        }
        return cart;
    }

    private ShoppingCart findCart(Long id) {
        return cartRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cart " + id + " was not found"));
    }

    private CartItem findItem(Long cartId, Long itemId) {
        return itemRepository.findById(itemId)
                .filter(item -> item.cartId().equals(cartId))
                .orElseThrow(() -> new ResourceNotFoundException("Item " + itemId + " was not found in cart " + cartId));
    }

    private GroceryProduct findProduct(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product " + id + " was not found"));
    }

    private CartResponse toResponse(ShoppingCart cart) {
        List<CartItemResponse> items = itemRepository.findByCartId(cart.id()).stream()
                .map(item -> toItemResponse(item, productRepository.findById(item.productId())
                        .map(GroceryProduct::price)
                        .orElse(null)))
                .toList();
        BigDecimal total = items.stream()
                .map(CartItemResponse::subtotal)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CartResponse(cart.id(), cart.customerId(), cart.createdAt(), cart.status(), items, total);
    }

    private CartItemResponse toItemResponse(CartItem item, BigDecimal unitPrice) {
        BigDecimal subtotal = unitPrice == null ? null : unitPrice.multiply(item.quantity());
        return new CartItemResponse(item.id(), item.cartId(), item.productId(), item.quantity(), unitPrice, subtotal);
    }
}
