package dev.obs;

import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Users and saved dashboards in PostgreSQL, sessions in Redis. */
@RestController
@RequestMapping("/api")
public class Auth {
    public record Login(String username, String password) {}

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final JdbcClient pg;
    private final StringRedisTemplate redis;
    private final String adminPassword;

    Auth(
            @Value("${obs.postgres-url}") String url,
            @Value("${obs.admin-password}") String adminPassword,
            StringRedisTemplate redis) {
        this.pg = JdbcClient.create(new DriverManagerDataSource(url, "obs", "obs"));
        this.redis = redis;
        this.adminPassword = adminPassword;
    }

    @PostConstruct
    void schema() {
        pg.sql("CREATE TABLE IF NOT EXISTS users (username text PRIMARY KEY, hash text NOT NULL)")
                .update();
        pg.sql(
                        "CREATE TABLE IF NOT EXISTS dashboards (username text PRIMARY KEY, services text NOT NULL)")
                .update();
        insert(new Login("admin", adminPassword));
    }

    private void insert(Login l) {
        pg.sql("INSERT INTO users VALUES (?, ?) ON CONFLICT DO NOTHING")
                .params(l.username(), encoder.encode(l.password()))
                .update();
    }

    @PostMapping("/login")
    Map<String, String> login(@RequestBody Login l) {
        var hash =
                pg.sql("SELECT hash FROM users WHERE username = ?")
                        .param(l.username())
                        .query(String.class)
                        .optional();
        if (hash.isEmpty() || !encoder.matches(l.password(), hash.get()))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        String token = UUID.randomUUID().toString();
        redis.opsForValue().set("session:" + token, l.username(), Duration.ofHours(8));
        return Map.of("token", token);
    }

    String user(String token) {
        return token == null ? null : redis.opsForValue().get("session:" + token);
    }

    @PostMapping("/users")
    void addUser(@RequestAttribute String user, @RequestBody Login l) {
        if (!user.equals("admin")) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        insert(l);
    }

    @GetMapping("/dashboard")
    List<String> dashboard(@RequestAttribute String user) {
        return pg.sql("SELECT services FROM dashboards WHERE username = ?")
                .param(user)
                .query(String.class)
                .optional()
                .filter(s -> !s.isEmpty())
                .map(s -> List.of(s.split(",")))
                .orElse(List.of());
    }

    @PutMapping("/dashboard")
    void save(@RequestAttribute String user, @RequestBody List<String> services) {
        pg.sql(
                        "INSERT INTO dashboards VALUES (?, ?) ON CONFLICT (username) DO UPDATE SET services = excluded.services")
                .params(user, String.join(",", services))
                .update();
    }
}
