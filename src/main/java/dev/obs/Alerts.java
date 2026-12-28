package dev.obs;

import jakarta.annotation.PostConstruct;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Fires when a metric's average over the last minute exceeds its threshold. */
@Component
public class Alerts {
    public record Rule(String service, String metric, double threshold) {
        boolean breached(double average) {
            return average > threshold;
        }
    }

    private final JdbcTemplate events;
    private final JdbcClient pg;
    private final Live live;
    private final String webhook;

    Alerts(
            JdbcTemplate events,
            Live live,
            @Value("${obs.postgres-url}") String url,
            @Value("${obs.webhook-url}") String webhook) {
        this.webhook = webhook;
        this.events = events;
        this.live = live;
        // Built here, not as a bean, so that the main DataSource stays ClickHouse.
        this.pg = JdbcClient.create(new DriverManagerDataSource(url, "obs", "obs"));
    }

    @PostConstruct
    void schema() {
        pg.sql(
                        """
            CREATE TABLE IF NOT EXISTS rules (service text, metric text, threshold float8 NOT NULL,
              firing boolean NOT NULL DEFAULT false, PRIMARY KEY (service, metric))""")
                .update();
        pg.sql(
                        """
            CREATE TABLE IF NOT EXISTS alert_history (service text, metric text, state text,
              value float8, at timestamptz DEFAULT now())""")
                .update();
    }

    List<Rule> rules() {
        return pg.sql("SELECT service, metric, threshold FROM rules").query(Rule.class).list();
    }

    void add(Rule r) {
        pg.sql(
                        """
            INSERT INTO rules (service, metric, threshold) VALUES (?, ?, ?)
            ON CONFLICT (service, metric) DO UPDATE SET threshold = excluded.threshold""")
                .params(r.service(), r.metric(), r.threshold())
                .update();
    }

    List<Map<String, Object>> history() {
        return pg.sql("SELECT * FROM alert_history ORDER BY at DESC LIMIT 100")
                .query()
                .listOfRows();
    }

    @Scheduled(fixedDelay = 5000)
    void evaluate() {
        for (Rule r : rules()) {
            Double avg =
                    events.queryForObject(
                            """
                SELECT if(count() = 0, 0, avg(value)) FROM events
                WHERE type = 'metric' AND service = ? AND name = ? AND ts > ?""",
                            Double.class,
                            r.service(),
                            r.metric(),
                            System.currentTimeMillis() - 60_000);
            boolean firing = avg != null && r.breached(avg);
            int changed =
                    pg.sql(
                                    "UPDATE rules SET firing = ? WHERE service = ? AND metric = ? AND firing <> ?")
                            .params(firing, r.service(), r.metric(), firing)
                            .update();
            if (changed == 0) continue;
            String state = firing ? "firing" : "resolved";
            pg.sql("INSERT INTO alert_history (service, metric, state, value) VALUES (?, ?, ?, ?)")
                    .params(r.service(), r.metric(), state, avg)
                    .update();
            notify(r.service() + " " + r.metric() + " " + state);
            live.send(
                    "{\"type\":\"alert\",\"service\":%s,\"message\":%s}"
                            .formatted(
                                    quote(r.service()),
                                    quote(r.metric() + " " + state + " at " + Math.round(avg))));
        }
    }

    /** Posts to a Slack-compatible webhook, if one is set. A failed send is logged, not retried. */
    private void notify(String text) {
        if (webhook.isBlank()) return;
        try {
            org.springframework.web.client.RestClient.create(webhook)
                    .post()
                    .body(Map.of("text", text))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(Alerts.class).warn("Alert webhook failed", e);
        }
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
