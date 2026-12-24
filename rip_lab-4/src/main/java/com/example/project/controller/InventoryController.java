package com.example.project.controller;

import com.example.project.dto.request.StockChangeRequest;
import com.example.project.dto.response.InventoryResponse;
import com.example.project.service.InventoryService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/products/{productId}/inventory")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping
    public List<InventoryResponse> getInventory(@PathVariable Long productId) {
        return inventoryService.getInventory(productId);
    }

    @PostMapping("/add")
    public InventoryResponse addStock(
            @PathVariable Long productId,
            @Valid @RequestBody StockChangeRequest request
    ) {
        return inventoryService.addStock(productId, request);
    }

    @PostMapping("/remove")
    public InventoryResponse removeStock(
            @PathVariable Long productId,
            @Valid @RequestBody StockChangeRequest request
    ) {
        return inventoryService.removeStock(productId, request);
    }
}
