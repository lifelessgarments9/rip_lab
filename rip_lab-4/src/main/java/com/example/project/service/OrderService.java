package com.example.project.service;

import com.example.project.dto.response.OrderResponse;
import com.example.project.entity.CartItem;
import com.example.project.entity.GroceryOrder;
import com.example.project.entity.OrderStatus;
import com.example.project.entity.OrderStockAllocation;
import com.example.project.entity.ShoppingCart;
import com.example.project.exception.BusinessConflictException;
import com.example.project.exception.ResourceNotFoundException;
import com.example.project.repository.InventoryRepository;
import com.example.project.repository.OrderRepository;
import com.example.project.repository.OrderStockAllocationRepository;
import com.example.project.service.InventoryService.StockAllocation;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
@Transactional
public class OrderService {
    private final JdbcTemplate jdbc;
    private final OrderRepository orders;
    private final CartService carts;
    private final InventoryService inventory;
    private final InventoryRepository stock;
    private final OrderStockAllocationRepository allocations;

    public OrderService(JdbcTemplate jdbc, OrderRepository orders, CartService carts, InventoryService inventory,
                        InventoryRepository stock, OrderStockAllocationRepository allocations) {
        this.orders = orders;
        this.jdbc = jdbc;
        this.carts = carts;
        this.inventory = inventory;
        this.stock = stock;
        this.allocations = allocations;
    }

    public OrderResponse checkout(Long cartId) {
        ShoppingCart cart = carts.lockForCheckout(cartId);
        List<CartItem> items = cart.getItems().stream()
                .sorted(Comparator.comparing(item -> item.getProduct().getId())).toList();
        List<StockAllocation> plan = new ArrayList<>();
        for (CartItem item : items) {
            plan.addAll(inventory.planAllocation(item.getProduct().getId(), item.getQuantity()));
        }

        plan.forEach(StockAllocation::deduct);
        BigDecimal total = BigDecimal.ZERO;
        for (CartItem item : items) {
            item.freezePrice();
            total = total.add(item.getUnitPrice().multiply(item.getQuantity()));
        }
        GroceryOrder order = orders.save(new GroceryOrder(cart, total));
        for (StockAllocation part : plan) {
            allocations.save(new OrderStockAllocation(order, part.inventory(), part.quantity()));
        }
        cart.checkOut();
        queueEvent(order);
        return toResponse(order);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(Long id) {
        return toResponse(orders.findById(id).orElseThrow(() -> missing(id)));
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getCustomerOrders(Long customerId) {
        return orders.findByCartCustomerIdOrderById(customerId).stream().map(this::toResponse).toList();
    }

    public OrderResponse cancelOrder(Long id) {
        GroceryOrder order = orders.lockById(id).orElseThrow(() -> missing(id));
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new BusinessConflictException("Order " + id + " has already been cancelled");
        }
        // Загружаем остатки под блокировкой до обращения к связям списаний.
        stock.lockOrderStock(id);
        for (OrderStockAllocation part : allocations.findByOrderIdOrderById(id)) {
            part.getInventory().changeQuantity(part.getQuantity());
        }
        order.cancel();
        queueEvent(order);
        return toResponse(order);
    }

    private void queueEvent(GroceryOrder order) {
        jdbc.update("insert into order_outbox(order_id,status) values (?,?)",
                order.getId(), order.getStatus().name());
    }

    private ResourceNotFoundException missing(Long id) {
        return new ResourceNotFoundException("Order " + id + " was not found");
    }

    private OrderResponse toResponse(GroceryOrder order) {
        return new OrderResponse(order.getId(), order.getCart().getCustomerId(), order.getCart().getId(),
                order.getTotalPrice(), order.getStatus(), order.getCreatedAt());
    }
}
