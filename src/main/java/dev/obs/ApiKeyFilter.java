package dev.obs;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public final class ApiKeyFilter extends OncePerRequestFilter {
    private final byte[] key;

    private final Auth auth;

    ApiKeyFilter(@Value("${obs.api-key}") String key, Auth auth) {
        this.auth = auth;
        if (key.isBlank()) throw new IllegalStateException("OBS_API_KEY must not be blank");
        this.key = key.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        return req.getServletPath().startsWith("/actuator/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getServletPath();
        if (path.equals("/api/login")) {
            chain.doFilter(req, res);
            return;
        }
        if (path.equals("/api/ingest") || path.startsWith("/v1/")) {
            String given = req.getHeader("X-API-Key");
            if (given != null
                    && MessageDigest.isEqual(
                            key, given.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                chain.doFilter(req, res);
            else res.sendError(401);
            return;
        }
        String header = req.getHeader("Authorization");
        // Browsers cannot set headers on a WebSocket, so /live takes a query parameter.
        String token =
                path.equals("/live")
                        ? req.getParameter("token")
                        : header != null && header.startsWith("Bearer ")
                                ? header.substring(7)
                                : null;
        String user = auth.user(token);
        if (user == null) {
            res.sendError(401);
            return;
        }
        req.setAttribute("user", user);
        chain.doFilter(req, res);
    }
}
