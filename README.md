# Observability Platform

Apps -> REST -> Kafka -> Spring Boot consumer -> ClickHouse, with alerts and WebSocket live updates.

## Demo
`cd web && npm install && npm run dev:demo` (Node 22). Sign in with demo / demo. All data is simulated in the browser.

## GitHub Pages
Push to GitHub with `main` as the branch, set Settings > Pages > Source to "GitHub Actions", then run "Deploy demo" from the Actions tab.

## Full stack in IntelliJ
Needs JDK 25, Docker, and IntelliJ with Maven support.
1. Open the folder and load the Maven project.
2. `docker compose up -d`
3. Run `App`.
4. `python send-sample.py`
5. `cd web && npm install && npm run dev`, open http://localhost:5173 and sign in as admin / admin-dev.

## API
Ingestion needs `X-API-Key`. Other calls need `Authorization: Bearer <token>` from POST /api/login.
POST /api/ingest, POST /v1/traces, /v1/metrics, /v1/logs (OTLP protobuf), GET /api/alerts/history, GET /api/events?type=log, GET /api/traces/{id}, GET and POST /api/rules

## OpenTelemetry Java agent
Set these on the application you want to trace:

    OTEL_SERVICE_NAME=orders
    OTEL_EXPORTER_OTLP_ENDPOINT=http://localhost:8080
    OTEL_EXPORTER_OTLP_HEADERS=X-API-Key=dev-key

## Operations
Log search: GET /api/logs/search?q=timeout (Elasticsearch).
Notifications: set OBS_WEBHOOK_URL to a Slack-compatible webhook.
Retention: OBS_RETENTION_DAYS (ClickHouse only, default 30).
Monitoring: Prometheus on :9090, Grafana on :3000 (admin/admin). Scraping assumes Docker Desktop.
Health and Prometheus endpoints need no API key.
Kubernetes: k8s/app.yml deploys the app only. Edit the image and addresses, supply Kafka, ClickHouse,
PostgreSQL and Elasticsearch, then create the secret: kubectl create secret generic obs --from-literal=api-key=YOUR_KEY --from-literal=admin-password=YOUR_PASSWORD

## Users, tests, TLS
The admin adds users with POST /api/users {"username","password"}. Sessions live in Redis for 8 hours.
Tests: `mvn verify` (needs Docker). Load test: `mvn gatling:test`. Benchmark: run OtlpBenchmark's main in IntelliJ.
TLS: set SPRING_PROFILES_ACTIVE=tls, TLS_KEYSTORE (PKCS12 path) and TLS_PASSWORD.

## Code quality
First format everything once and commit the result: `mvn spotless:apply`, then `cd web && npm install && npm run format`.
Java: `mvn verify` runs Spotless (google-java-format, AOSP style) and SpotBugs.
TypeScript: `npm run check` runs Biome, ESLint (type-aware, React hooks) and the type checker.
