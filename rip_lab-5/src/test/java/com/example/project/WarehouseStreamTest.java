package com.example.project;

import com.example.project.controller.WarehouseController;
import com.example.project.warehouse.Warehouse;
import java.util.List;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import reactor.test.StepVerifier;

class WarehouseStreamTest {
    @Test
    void replayStopsAtCancellation() {
        var pick = new Warehouse.Task(1,7,"PICK");
        var cancel = new Warehouse.Task(2,7,"CANCEL");
        Warehouse warehouse = new Warehouse(null,null) {
            @Override public List<Task> history(long id) { return List.of(pick,cancel); }
        };
        var api = new WarehouseController(warehouse);
        StepVerifier.create(api.latest(7)).expectNext(cancel).expectComplete().verify(Duration.ofSeconds(5));
        StepVerifier.create(api.stream(7)).expectNext(pick,cancel).expectComplete().verify(Duration.ofSeconds(5));
    }

    @Test
    void followsChangesWithoutRepeatingTheOldTask() {
        var pick = new Warehouse.Task(3,8,"PICK");
        var cancel = new Warehouse.Task(4,8,"CANCEL");
        var reads = new java.util.concurrent.atomic.AtomicInteger();
        Warehouse warehouse = new Warehouse(null,null) {
            @Override public List<Task> history(long id) {
                return switch (reads.incrementAndGet()) {
                    case 1 -> List.of();
                    case 2 -> List.of(pick);
                    default -> List.of(pick,cancel);
                };
            }
        };
        var stream = new WarehouseController(warehouse).stream(8);
        org.junit.jupiter.api.Assertions.assertEquals(0, reads.get());
        StepVerifier.create(stream).expectNext(pick,cancel).expectComplete().verify(Duration.ofSeconds(10));
    }

    @Test
    void returns404BeforeFirstEvent() {
        Warehouse warehouse = new Warehouse(null,null) {
            @Override public List<Task> history(long id) { return List.of(); }
        };
        StepVerifier.create(new WarehouseController(warehouse).latest(9))
                .expectErrorMatches(e -> e instanceof org.springframework.web.server.ResponseStatusException ex
                        && ex.getStatusCode().value() == 404)
                .verify(Duration.ofSeconds(5));
    }
}
