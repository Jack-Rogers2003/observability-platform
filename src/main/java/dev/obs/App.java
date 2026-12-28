package dev.obs;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class App {
    /** If storage is down, keep retrying so that events are not skipped. */
    @org.springframework.context.annotation.Bean
    org.springframework.kafka.listener.CommonErrorHandler retryForever() {
        return new org.springframework.kafka.listener.DefaultErrorHandler(
                new org.springframework.util.backoff.FixedBackOff(5000, Long.MAX_VALUE));
    }

    public static void main(String[] args) {
        SpringApplication.run(App.class, args);
    }
}
