package dev.obs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class Api {
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final JdbcTemplate db;
    private final Alerts alerts;

    Api(KafkaTemplate<String, String> kafka, ObjectMapper json, JdbcTemplate db, Alerts alerts) {
        this.kafka = kafka;
        this.json = json;
        this.db = db;
        this.alerts = alerts;
    }

    @PostMapping("/ingest")
    void ingest(@RequestBody List<Event> events) throws JsonProcessingException {
        if (events.size() > 1000
                || !events.stream()
                        .allMatch(
                                e ->
                                        e != null
                                                && Set.of("metric", "log", "span")
                                                        .contains(e.type())))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "Send up to 1000 metric, log or span events");
        for (Event e : events) kafka.send("events", e.service(), json.writeValueAsString(e));
    }

    @GetMapping("/events")
    List<Map<String, Object>> events(@RequestParam String type) {
        return db.queryForList(
                "SELECT * FROM events WHERE type = ? ORDER BY ts DESC LIMIT 200", type);
    }

    @GetMapping("/traces/{id}")
    List<Map<String, Object>> trace(@PathVariable String id) {
        return db.queryForList(
                "SELECT * FROM events WHERE type = 'span' AND traceId = ? ORDER BY ts", id);
    }

    @GetMapping("/rules")
    Collection<Alerts.Rule> rules() {
        return alerts.rules();
    }

    @GetMapping("/alerts/history")
    List<Map<String, Object>> history() {
        return alerts.history();
    }

    @PostMapping("/rules")
    void addRule(@RequestBody Alerts.Rule rule) {
        alerts.add(rule);
    }
}
