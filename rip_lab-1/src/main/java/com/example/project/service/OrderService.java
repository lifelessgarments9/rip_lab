package com.example.project.service;

import com.example.project.dto.response.CartItemResponse;
import com.example.project.dto.response.CartResponse;
import com.example.project.dto.response.OrderResponse;
import com.example.project.entity.GroceryOrder;
import com.example.project.entity.OrderStatus;
import com.example.project.exception.BusinessConflictException;
import com.example.project.exception.ResourceNotFoundException;
import com.example.project.repository.OrderRepository;
import com.example.project.service.InventoryService.StockAllocation;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final CartService cartService;
    private final InventoryService inventoryService;
    private final Map<Long, List<StockAllocation>> outstandingAllocations = new HashMap<>();

    public OrderService(OrderRepository orderRepository, CartService cartService, InventoryService inventoryService) {
        this.orderRepository = orderRepository;
        this.cartService = cartService;
        this.inventoryService = inventoryService;
    }

    public OrderResponse checkout(Long cartId) {
        // A single monitor covers cart edits, product changes and warehouse stock changes.
        synchronized (inventoryService) {
            CartResponse cart = cartService.validateCart(cartId);
            List<StockAllocation> allocations = new ArrayList<>();
            for (CartItemResponse item : cart.items()) {
                allocations.addAll(inventoryService.allocateStock(item.productId(), item.quantity()));
            }

            GroceryOrder order = orderRepository.save(new GroceryOrder(
                    null, cart.customerId(), cartId, cart.totalPrice(), OrderStatus.CREATED, LocalDateTime.now()
            ));
            outstandingAllocations.put(order.id(), List.copyOf(allocations));
            cartService.closeCart(cart);
            return toResponse(order);
        }
    }

    public OrderResponse getOrder(Long id) {
        synchronized (inventoryService) {
            return toResponse(findOrder(id));
        }
    }

    public List<OrderResponse> getCustomerOrders(Long customerId) {
        synchronized (inventoryService) {
            return orderRepository.findByCustomerId(customerId).stream()
                    .map(this::toResponse)
                    .toList();
        }
    }

    public OrderResponse cancelOrder(Long id) {
        synchronized (inventoryService) {
            GroceryOrder order = findOrder(id);
            if (order.status() == OrderStatus.CANCELLED) {
                throw new BusinessConflictException("Order " + id + " has already been cancelled");
            }

            inventoryService.restoreAllocations(outstandingAllocations.get(id));
            GroceryOrder cancelled = orderRepository.save(new GroceryOrder(
                    id, order.customerId(), order.cartId(), order.totalPrice(), OrderStatus.CANCELLED, order.createdAt()
            ));
            outstandingAllocations.remove(id);
            return toResponse(cancelled);
        }
    }

    boolean hasOutstandingStock(Long productId) {
        synchronized (inventoryService) {
            return outstandingAllocations.values().stream()
                    .flatMap(List::stream)
                    .anyMatch(allocation -> allocation.productId().equals(productId));
        }
    }

    private GroceryOrder findOrder(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " was not found"));
    }

    private OrderResponse toResponse(GroceryOrder order) {
        return new OrderResponse(
                order.id(), order.customerId(), order.cartId(), order.totalPrice(), order.status(), order.createdAt()
        );
    }
}
