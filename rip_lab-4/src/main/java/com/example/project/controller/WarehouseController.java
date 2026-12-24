package com.example.project.controller;

import com.example.project.warehouse.Warehouse;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/warehouse/orders/{orderId}")
public class WarehouseController {
    private final Warehouse warehouse;

    public WarehouseController(Warehouse warehouse) {
        this.warehouse = warehouse;
    }

    @GetMapping("/events")
    public List<Warehouse.Task> events(@PathVariable long orderId) {
        return warehouse.history(orderId);
    }
}
