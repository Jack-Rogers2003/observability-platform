package dev.obs;

import io.opentelemetry.proto.collector.trace.v1.ExportTraceServiceRequest;
import io.opentelemetry.proto.trace.v1.*;
import org.openjdk.jmh.annotations.*;

@State(Scope.Benchmark)
@Fork(1)
public class OtlpBenchmark {
    private final ExportTraceServiceRequest request =
            ExportTraceServiceRequest.newBuilder()
                    .addResourceSpans(
                            ResourceSpans.newBuilder()
                                    .addScopeSpans(
                                            ScopeSpans.newBuilder()
                                                    .addSpans(Span.newBuilder().setName("GET /"))))
                    .build();

    @Benchmark
    public Object map() {
        return Otlp.map(request);
    }

    public static void main(String[] args) throws Exception {
        org.openjdk.jmh.Main.main(new String[] {"OtlpBenchmark"});
    }
}
