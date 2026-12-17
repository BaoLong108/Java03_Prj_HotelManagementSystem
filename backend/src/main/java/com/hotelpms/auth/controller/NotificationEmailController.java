package com.hotelpms.auth.controller;

import com.hotelpms.auth.repository.UserRepository;
import com.hotelpms.shared.api.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/customers/me/notification-email")
class NotificationEmailController {
    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final AuthRateLimit limit;
    private final boolean enabled;

    NotificationEmailController(JdbcTemplate jdbc, UserRepository users, PasswordEncoder passwords, AuthRateLimit limit,
                                @Value("${app.confirmation-mail.enabled:false}") boolean enabled) {
        this.jdbc = jdbc;
        this.users = users;
        this.passwords = passwords;
        this.limit = limit;
        this.enabled = enabled;
    }

    record Contact(String maskedEmail, boolean useLoginEmail, boolean mailEnabled) {}
    record Change(@NotBlank @Email @Size(max = 255) @Pattern(regexp = "^[^\\s@,;<>]+@[^\\s@,;<>]+[.][^\\s@,;<>]+$") String email,
                  @NotBlank @Size(max = 72) String password) {}

    @GetMapping
    Contact get(@AuthenticationPrincipal Jwt jwt) {
        return contact(Long.parseLong(jwt.getSubject()));
    }

    @PutMapping
    Contact change(@AuthenticationPrincipal Jwt jwt, @RequestBody @Valid Change change, HttpServletRequest request) {
        limit.requireAllowance("login", request.getRemoteAddr(), 30);
        long id = Long.parseLong(jwt.getSubject());
        var user = users.findById(id).filter(u -> u.isActive()).orElseThrow(NotificationEmailController::missing);
        if (change.password().getBytes(StandardCharsets.UTF_8).length > 72
                || !passwords.matches(change.password(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_MISMATCH", "Mật khẩu hiện tại không đúng.");
        }
        String email = change.email().toLowerCase(Locale.ROOT);
        if (jdbc.update("UPDATE customer_profiles SET notification_email=?,updated_at=now() WHERE user_id=?",
                email.equalsIgnoreCase(user.getEmail()) ? null : email, id) != 1) throw missing();
        return contact(id);
    }

    private Contact contact(long id) {
        return jdbc.query("""
                SELECT COALESCE(p.notification_email,u.email), p.notification_email IS NULL
                FROM customer_profiles p JOIN app_users u ON u.id=p.user_id WHERE p.user_id=?
                """, (rs, i) -> {
            String email = rs.getString(1);
            int at = email.lastIndexOf('@');
            String masked = at < 1 ? "***" : email.substring(0, Math.min(2, at)) + "***" + email.substring(at);
            return new Contact(masked, rs.getBoolean(2), enabled);
        }, id).stream().findFirst().orElseThrow(NotificationEmailController::missing);
    }

    private static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND", "Không tìm thấy hồ sơ khách hàng.");
    }
}
