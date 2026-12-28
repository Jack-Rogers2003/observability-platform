package dev.obs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.protobuf.InvalidProtocolBufferException;
import io.opentelemetry.proto.collector.logs.v1.ExportLogsServiceRequest;
import io.opentelemetry.proto.collector.metrics.v1.ExportMetricsServiceRequest;
import io.opentelemetry.proto.collector.trace.v1.ExportTraceServiceRequest;
import io.opentelemetry.proto.common.v1.KeyValue;
import io.opentelemetry.proto.metrics.v1.NumberDataPoint;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.*;

/** OTLP/HTTP protobuf trace receiver, usable by OpenTelemetry SDKs and the Java agent. */
@RestController
public class Otlp {
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;

    Otlp(KafkaTemplate<String, String> kafka, ObjectMapper json) {
        this.kafka = kafka;
        this.json = json;
    }

    @PostMapping(value = "/v1/traces", consumes = "application/x-protobuf")
    ResponseEntity<byte[]> traces(@RequestBody byte[] body) throws JsonProcessingException {
        try {
            for (Event e : map(ExportTraceServiceRequest.parseFrom(body)))
                kafka.send("events", e.service(), json.writeValueAsString(e));
        } catch (InvalidProtocolBufferException bad) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok()
                .header("Content-Type", "application/x-protobuf")
                .body(new byte[0]);
    }

    @PostMapping(value = "/v1/logs", consumes = "application/x-protobuf")
    ResponseEntity<byte[]> logs(@RequestBody byte[] body)
            throws JsonProcessingException, InvalidProtocolBufferException {
        List<Event> events = new ArrayList<>();
        for (var resource : ExportLogsServiceRequest.parseFrom(body).getResourceLogsList()) {
            String service = service(resource.getResource().getAttributesList());
            for (var scope : resource.getScopeLogsList())
                for (var l : scope.getLogRecordsList())
                    events.add(
                            new Event(
                                    "log",
                                    service,
                                    "",
                                    0,
                                    l.getSeverityText(),
                                    l.getBody().getStringValue(),
                                    HexFormat.of().formatHex(l.getTraceId().toByteArray()),
                                    HexFormat.of().formatHex(l.getSpanId().toByteArray()),
                                    "",
                                    (l.getTimeUnixNano() != 0
                                                    ? l.getTimeUnixNano()
                                                    : l.getObservedTimeUnixNano())
                                            / 1_000_000));
        }
        return publish(events);
    }

    @PostMapping(value = "/v1/metrics", consumes = "application/x-protobuf")
    ResponseEntity<byte[]> metrics(@RequestBody byte[] body)
            throws JsonProcessingException, InvalidProtocolBufferException {
        List<Event> events = new ArrayList<>();
        for (var resource : ExportMetricsServiceRequest.parseFrom(body).getResourceMetricsList()) {
            String service = service(resource.getResource().getAttributesList());
            for (var scope : resource.getScopeMetricsList())
                for (var m : scope.getMetricsList()) {
                    var points =
                            m.hasGauge()
                                    ? m.getGauge().getDataPointsList()
                                    : m.getSum().getDataPointsList();
                    for (var p : points)
                        events.add(
                                metric(
                                        service,
                                        m.getName(),
                                        p.getValueCase() == NumberDataPoint.ValueCase.AS_INT
                                                ? p.getAsInt()
                                                : p.getAsDouble(),
                                        p.getTimeUnixNano()));
                    for (var p : m.getHistogram().getDataPointsList())
                        if (p.getCount() > 0)
                            events.add(
                                    metric(
                                            service,
                                            m.getName(),
                                            p.getSum() / p.getCount(),
                                            p.getTimeUnixNano()));
                }
        }
        return publish(events);
    }

    private static Event metric(String service, String name, double value, long nanos) {
        return new Event("metric", service, name, value, "", "", "", "", "", nanos / 1_000_000);
    }

    private static String service(List<KeyValue> attributes) {
        return attributes.stream()
                .filter(a -> a.getKey().equals("service.name"))
                .map(a -> a.getValue().getStringValue())
                .findFirst()
                .orElse("unknown");
    }

    private ResponseEntity<byte[]> publish(List<Event> events) throws JsonProcessingException {
        for (Event e : events) kafka.send("events", e.service(), json.writeValueAsString(e));
        return ResponseEntity.ok()
                .header("Content-Type", "application/x-protobuf")
                .body(new byte[0]);
    }

    static List<Event> map(ExportTraceServiceRequest request) {
        var hex = HexFormat.of();
        List<Event> events = new ArrayList<>();
        for (var resource : request.getResourceSpansList()) {
            String service = service(resource.getResource().getAttributesList());
            for (var scope : resource.getScopeSpansList())
                for (var s : scope.getSpansList())
                    events.add(
                            new Event(
                                    "span",
                                    service,
                                    s.getName(),
                                    (s.getEndTimeUnixNano() - s.getStartTimeUnixNano()) / 1e6,
                                    "",
                                    "",
                                    hex.formatHex(s.getTraceId().toByteArray()),
                                    hex.formatHex(s.getSpanId().toByteArray()),
                                    hex.formatHex(s.getParentSpanId().toByteArray()),
                                    s.getStartTimeUnixNano() / 1_000_000));
        }
        return events;
    }
}
