package dev.obs;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.*;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.junit.jupiter.Container;

@Testcontainers
class AuthContainerTest {
    @Container
    static PostgreSQLContainer<?> pg =
            new PostgreSQLContainer<>("postgres:17").withUsername("obs").withPassword("obs");

    @Container
    static GenericContainer<?> redis =
            new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Test
    void loginCreatesASession() {
        var factory = new LettuceConnectionFactory(redis.getHost(), redis.getMappedPort(6379));
        factory.afterPropertiesSet();
        factory.start();
        var auth = new Auth(pg.getJdbcUrl(), "secret", new StringRedisTemplate(factory));
        auth.schema();
        String token = auth.login(new Auth.Login("admin", "secret")).get("token");
        assertEquals("admin", auth.user(token));
        factory.destroy();
    }
}
