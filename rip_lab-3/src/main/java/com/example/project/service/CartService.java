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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

@Service
@Transactional
public class CartService {
    private final CartRepository carts;
    private final CartItemRepository items;
    private final ProductService products;
    private final InventoryService inventory;

    public CartService(CartRepository carts, CartItemRepository items, ProductService products,
                       InventoryService inventory) {
        this.carts = carts;
        this.items = items;
        this.products = products;
        this.inventory = inventory;
    }

    public CartResponse createCart(CreateCartRequest request) {
        return toResponse(carts.save(new ShoppingCart(request.customerId())));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CartResponse getCart(Long id) {
        return toResponse(carts.findById(id).orElseThrow(() -> missing(id)));
    }

    public CartItemResponse addItem(Long cartId, AddCartItemRequest request) {
        ShoppingCart cart = lockActiveCart(cartId);
        GroceryProduct product = products.lockProduct(request.productId());
        CartItem item = items.findByCartIdAndProductId(cartId, product.getId())
                .orElseGet(() -> new CartItem(cart, product, BigDecimal.ZERO));
        item.setQuantity(item.getQuantity().add(request.quantity()));
        return toItemResponse(items.save(item));
    }

    public CartItemResponse updateItem(Long cartId, Long itemId, UpdateCartItemRequest request) {
        lockActiveCart(cartId);
        CartItem item = findItem(cartId, itemId);
        products.lockProduct(item.getProduct().getId());
        item.setQuantity(request.quantity());
        return toItemResponse(item);
    }

    public void removeItem(Long cartId, Long itemId) {
        lockActiveCart(cartId);
        items.delete(findItem(cartId, itemId));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BigDecimal calculateTotal(Long cartId) {
        return getCart(cartId).totalPrice();
    }

    public ShoppingCart lockActiveCart(Long id) {
        ShoppingCart cart = carts.lockById(id).orElseThrow(() -> missing(id));
        if (cart.getStatus() != CartStatus.ACTIVE) {
            throw new BusinessConflictException("Cart " + id + " has already been checked out");
        }
        return cart;
    }

    public ShoppingCart lockForCheckout(Long cartId) {
        ShoppingCart cart = lockActiveCart(cartId);
        if (cart.getItems().isEmpty()) {
            throw new BusinessConflictException("Cannot check out an empty cart");
        }
        cart.getItems().stream().map(item -> item.getProduct().getId())
                .sorted().forEach(products::lockProduct);
        return cart;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CartResponse validateCart(Long cartId) {
        CartResponse cart = getCart(cartId);
        if (cart.status() != CartStatus.ACTIVE) {
            throw new BusinessConflictException("Cart " + cartId + " has already been checked out");
        }
        if (cart.items().isEmpty()) {
            throw new BusinessConflictException("Cannot check out an empty cart");
        }
        for (CartItemResponse item : cart.items()) {
            if (!inventory.isAvailable(item.productId(), item.quantity())) {
                throw new BusinessConflictException("Insufficient stock for product " + item.productId());
            }
        }
        return cart;
    }

    private ResourceNotFoundException missing(Long id) {
        return new ResourceNotFoundException("Cart " + id + " was not found");
    }

    private CartItem findItem(Long cartId, Long itemId) {
        return items.findByCartIdAndId(cartId, itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Item " + itemId + " was not found in cart " + cartId));
    }

    private CartResponse toResponse(ShoppingCart cart) {
        List<CartItemResponse> lines = cart.getItems().stream().map(this::toItemResponse).toList();
        BigDecimal total = lines.stream().map(CartItemResponse::subtotal)
                .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CartResponse(cart.getId(), cart.getCustomerId(), cart.getCreatedAt(), cart.getStatus(), lines, total);
    }

    private CartItemResponse toItemResponse(CartItem item) {
        GroceryProduct product = item.getProduct();
        BigDecimal price = item.getUnitPrice();
        if (price == null && !product.isDeleted()) {
            price = product.getPrice();
        }
        BigDecimal subtotal = price == null ? null : price.multiply(item.getQuantity());
        return new CartItemResponse(item.getId(), item.getCart().getId(), product.getId(),
                item.getQuantity(), price, subtotal);
    }
}
