package com.example.project.service;

import com.example.project.entity.OrderStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.concurrent.TimeUnit;

@Component
@EnableScheduling
public class OrderPublisher {
    public static final String TOPIC = "grocery.orders.v1";
    public record Event(long eventId, long orderId, OrderStatus status) {}

    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String,String> kafka;
    private final ObjectMapper json;

    public OrderPublisher(JdbcTemplate jdbc, KafkaTemplate<String,String> kafka, ObjectMapper json) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.json = json;
    }

    @Bean
    NewTopic orderTopic() {
        return new NewTopic(TOPIC, 1, (short) 1);
    }

    // The outbox row remains pending on timeout. Retries reuse its event ID.
    @Scheduled(fixedDelay = 300)
    @Transactional(rollbackFor = Exception.class)
    public void publish() throws Exception {
        var batch = jdbc.query("""
                select id, order_id, status from order_outbox where sent_at is null
                order by id limit 20 for update
                """, (rs,n) -> new Event(rs.getLong(1),rs.getLong(2),OrderStatus.valueOf(rs.getString(3))));
        for (Event e : batch) {
            kafka.send(TOPIC, Long.toString(e.orderId()), json.writeValueAsString(e))
                    .get(12, TimeUnit.SECONDS);
            jdbc.update("update order_outbox set sent_at=now() where id=?", e.eventId());
        }
    }
}
