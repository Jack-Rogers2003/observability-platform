package dev.obs;

import java.util.Objects;

/** One metric, log line or span. value is the metric value, or a span's duration in ms. */
public record Event(
        String type,
        String service,
        String name,
        double value,
        String level,
        String message,
        String traceId,
        String spanId,
        String parentId,
        long ts) {
    public Event {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(service, "service");
        name = Objects.requireNonNullElse(name, "");
        level = Objects.requireNonNullElse(level, "");
        message = Objects.requireNonNullElse(message, "");
        traceId = Objects.requireNonNullElse(traceId, "");
        spanId = Objects.requireNonNullElse(spanId, "");
        parentId = Objects.requireNonNullElse(parentId, "");
        if (ts == 0) ts = System.currentTimeMillis();
    }
}
