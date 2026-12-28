package dev.obs;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.handler.*;

@Configuration
@EnableWebSocket
public class Live extends TextWebSocketHandler implements WebSocketConfigurer {
    private final Set<WebSocketSession> sessions = ConcurrentHashMap.newKeySet();

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(this, "/live").setAllowedOriginPatterns("http://localhost:[*]");
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession s) {
        sessions.add(new ConcurrentWebSocketSessionDecorator(s, 2000, 1 << 20));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession s, CloseStatus status) {
        sessions.removeIf(x -> x.getId().equals(s.getId()));
    }

    void send(String text) {
        for (WebSocketSession s : sessions) {
            try {
                s.sendMessage(new TextMessage(text));
            } catch (IOException | RuntimeException e) {
                sessions.remove(s);
            }
        }
    }
}
