package dev.obs;

import static io.gatling.javaapi.core.CoreDsl.*;
import static io.gatling.javaapi.http.HttpDsl.*;

import io.gatling.javaapi.core.Simulation;

public class IngestSimulation extends Simulation {
    {
        var send =
                scenario("ingest")
                        .exec(
                                http("ingest")
                                        .post("/api/ingest")
                                        .header("X-API-Key", "dev-key")
                                        .body(
                                                StringBody(
                                                        "[{\"type\":\"metric\",\"service\":\"load\",\"name\":\"latency_ms\",\"value\":100}]"))
                                        .check(status().is(200)));
        setUp(send.injectOpen(constantUsersPerSec(100).during(30)))
                .protocols(
                        http.baseUrl("http://localhost:8080")
                                .contentTypeHeader("application/json"));
    }
}
