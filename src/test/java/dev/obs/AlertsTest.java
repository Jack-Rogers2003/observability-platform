package dev.obs;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class AlertsTest {
    @Test
    void firesOnlyAboveThreshold() {
        var rule = new Alerts.Rule("checkout", "latency_ms", 400);
        assertTrue(rule.breached(401));
        assertFalse(rule.breached(400));
    }
}
