package dev.obs;

import jakarta.annotation.PostConstruct;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Kafka -> ClickHouse -> live dashboards. */
@Component
public class Pipeline {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final Live live;

    private final KafkaTemplate<String, String> kafka;

    Pipeline(JdbcTemplate db, ObjectMapper json, Live live, KafkaTemplate<String, String> kafka) {
        this.db = db;
        this.json = json;
        this.live = live;
        this.kafka = kafka;
    }

    @org.springframework.beans.factory.annotation.Value("${obs.retention-days}")
    private int retentionDays;

    @PostConstruct
    void schema() {
        db.execute(
                """
            CREATE TABLE IF NOT EXISTS events (type String, service String, name String, value Float64,
              level String, message String, traceId String, spanId String, parentId String, ts Int64)
            ENGINE = MergeTree ORDER BY (type, service, name, ts)""");
        db.execute(
                "ALTER TABLE events MODIFY TTL toDateTime(intDiv(ts, 1000)) + INTERVAL "
                        + retentionDays
                        + " DAY");
    }

    @KafkaListener(topics = "events")
    void consume(List<String> batch) {
        List<String> good = new ArrayList<>();
        List<Object[]> rows = new ArrayList<>();
        for (String s : batch) {
            Event e;
            try {
                e = json.readValue(s, Event.class);
            } catch (JacksonException bad) {
                kafka.send("events.dlt", s).join();
                continue;
            }
            good.add(s);
            rows.add(
                    new Object[] {
                        e.type(),
                        e.service(),
                        e.name(),
                        e.value(),
                        e.level(),
                        e.message(),
                        e.traceId(),
                        e.spanId(),
                        e.parentId(),
                        e.ts()
                    });
        }
        db.batchUpdate("INSERT INTO events VALUES (?,?,?,?,?,?,?,?,?,?)", rows);
        good.forEach(live::send);
    }
}
