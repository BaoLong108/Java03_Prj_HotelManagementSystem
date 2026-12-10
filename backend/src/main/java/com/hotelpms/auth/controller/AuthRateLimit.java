package com.hotelpms.auth.controller;

import com.hotelpms.shared.api.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AuthRateLimit {
    private final JdbcTemplate jdbc;
    private final boolean enabled;

    AuthRateLimit(JdbcTemplate jdbc, @Value("${app.auth.rate-limit.enabled:false}") boolean enabled) {
        this.jdbc = jdbc;
        this.enabled = enabled;
    }

    void requireAllowance(String operation, String clientAddress, int limit) {
        if (!enabled) return;
        int requests = jdbc.queryForObject("""
                INSERT INTO auth_rate_windows(operation, client_hash, window_at, requests)
                VALUES (?, ?, date_trunc('minute', now()), 1)
                ON CONFLICT (operation, client_hash, window_at)
                DO UPDATE SET requests = least(auth_rate_windows.requests + 1, ?)
                RETURNING requests
                """, Integer.class, operation, hash(clientAddress), limit + 1);
        if (requests > limit) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AUTH_RATE_LIMIT",
                    "Bạn đã thử quá nhiều lần. Vui lòng thử lại sau một phút.");
        }
    }

    @Scheduled(fixedDelay = 3_600_000)
    void purge() {
        if (enabled) jdbc.update("DELETE FROM auth_rate_windows WHERE window_at < now() - interval '1 hour'");
    }

    private static String hash(String address) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(address.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by Java", exception);
        }
    }
}
