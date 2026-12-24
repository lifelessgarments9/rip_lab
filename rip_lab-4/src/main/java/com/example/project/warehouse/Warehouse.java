package com.example.project.warehouse;

import com.example.project.service.OrderPublisher;
import com.example.project.service.OrderPublisher.Event;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

@Service
public class Warehouse {
    public record Task(long eventId, long orderId, String action) {}
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public Warehouse(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @KafkaListener(topics = OrderPublisher.TOPIC)
    public void consume(String message) throws JsonProcessingException {
        Event e = json.readValue(message, Event.class);
        String action = switch (e.status()) {
            case CREATED -> "PICK";
            case CANCELLED -> "CANCEL";
        };
        jdbc.update("""
                insert into warehouse_events(event_id, order_id, action)
                values (?,?,?) on conflict do nothing
                """, e.eventId(), e.orderId(), action);
    }

    public List<Task> history(long orderId) {
        return jdbc.query("""
                select event_id,order_id,action from warehouse_events
                where order_id=? order by event_id
                """, (rs,n) -> new Task(rs.getLong(1),rs.getLong(2),rs.getString(3)), orderId);
    }
}
