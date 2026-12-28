package dev.obs;

import static org.junit.jupiter.api.Assertions.*;

import io.opentelemetry.proto.collector.trace.v1.ExportTraceServiceRequest;
import io.opentelemetry.proto.trace.v1.*;
import org.junit.jupiter.api.Test;

class OtlpTest {
    @Test
    void convertsNanosecondsToMilliseconds() {
        var span =
                Span.newBuilder()
                        .setName("GET /")
                        .setStartTimeUnixNano(1_000_000)
                        .setEndTimeUnixNano(3_500_000);
        var request =
                ExportTraceServiceRequest.newBuilder()
                        .addResourceSpans(
                                ResourceSpans.newBuilder()
                                        .addScopeSpans(ScopeSpans.newBuilder().addSpans(span)))
                        .build();
        var event = Otlp.map(request).getFirst();
        assertEquals(2.5, event.value());
        assertEquals("unknown", event.service());
    }
}
