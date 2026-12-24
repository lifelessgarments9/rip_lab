package com.example.project.controller;

import com.example.project.warehouse.Warehouse;
import java.util.List;
import reactor.core.publisher.*;
import reactor.core.scheduler.Schedulers;
import java.time.Duration;
import org.springframework.http.MediaType;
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

    @GetMapping("/latest")
    public Mono<Warehouse.Task> latest(@PathVariable long orderId) {
        return snapshot(orderId).flatMapIterable(tasks -> tasks).last()
                .onErrorMap(java.util.NoSuchElementException.class, ex ->
                        new org.springframework.web.server.ResponseStatusException(
                                org.springframework.http.HttpStatus.NOT_FOUND, "No warehouse events yet"));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<Warehouse.Task> stream(@PathVariable long orderId) {
        // Replay durable history on connect, then poll sequentially without overlapping reads.
        return snapshot(orderId).repeatWhen(done -> done.delayElements(Duration.ofSeconds(1)))
                .flatMapIterable(tasks -> tasks)
                .distinct(Warehouse.Task::eventId)
                .takeUntil(task -> task.action().equals("CANCEL"))
                .take(Duration.ofMinutes(4));
    }

    private Mono<List<Warehouse.Task>> snapshot(long orderId) {
        return Mono.fromCallable(() -> warehouse.history(orderId))
                .subscribeOn(Schedulers.boundedElastic());
    }
}
