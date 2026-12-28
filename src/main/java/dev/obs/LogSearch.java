package dev.obs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;

/**
 * Copies logs into Elasticsearch with its own consumer group, so it fails and retries
 * independently.
 */
@RestController
public class LogSearch {
    private final RestClient elastic;
    private final ObjectMapper json;

    LogSearch(@Value("${obs.elastic-url}") String url, ObjectMapper json) {
        this.elastic = RestClient.create(url);
        this.json = json;
    }

    @KafkaListener(topics = "events", groupId = "obs-elastic")
    void index(List<String> batch) {
        var bulk = new StringBuilder();
        for (String s : batch) {
            try {
                Event e = json.readValue(s, Event.class);
                if (!e.type().equals("log")) continue;
                // A content-based id means a retried batch does not create duplicates.
                bulk.append("{\"index\":{\"_id\":\"")
                        .append(UUID.nameUUIDFromBytes(s.getBytes(StandardCharsets.UTF_8)))
                        .append("\"}}\n")
                        .append(json.writeValueAsString(e))
                        .append('\n');
            } catch (JsonProcessingException bad) {
                // Pipeline sends unreadable messages to the dead-letter topic.
            }
        }
        if (bulk.isEmpty()) return;
        String reply =
                elastic.post()
                        .uri("/logs/_bulk")
                        .contentType(MediaType.parseMediaType("application/x-ndjson"))
                        .body(bulk.toString().getBytes(StandardCharsets.UTF_8))
                        .retrieve()
                        .body(String.class);
        if (reply == null || reply.contains("\"errors\":true"))
            throw new IllegalStateException("Elasticsearch rejected logs");
    }

    @GetMapping(value = "/api/logs/search", produces = "application/json")
    String search(@RequestParam String q) {
        return elastic.post()
                .uri("/logs/_search")
                .contentType(MediaType.APPLICATION_JSON)
                .body(
                        Map.of(
                                "size",
                                100,
                                "query",
                                Map.of(
                                        "simple_query_string",
                                        Map.of(
                                                "query",
                                                q,
                                                "fields",
                                                List.of("message", "service", "level")))))
                .retrieve()
                .body(String.class);
    }
}
