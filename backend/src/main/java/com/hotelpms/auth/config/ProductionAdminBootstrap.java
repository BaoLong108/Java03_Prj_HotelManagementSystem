package com.hotelpms.auth.config;

import com.hotelpms.auth.entity.DemoAccountEmails;
import com.hotelpms.auth.entity.RoleCode;
import com.hotelpms.auth.entity.User;
import com.hotelpms.auth.repository.RoleRepository;
import com.hotelpms.auth.repository.UserRepository;
import com.hotelpms.auth.validation.PasswordValidator;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("(prod | production) & !dev & !staging & !test")
public class ProductionAdminBootstrap implements ApplicationRunner {
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;
    private final JdbcTemplate jdbc;
    private final boolean enabled;
    private final String email;
    private final String password;
    private final String name;

    ProductionAdminBootstrap(UserRepository users, RoleRepository roles, PasswordEncoder encoder, JdbcTemplate jdbc,
            @Value("${app.admin-bootstrap.enabled:false}") boolean enabled,
            @Value("${app.admin-bootstrap.email}") String email, @Value("${app.admin-bootstrap.password}") String password,
            @Value("${app.admin-bootstrap.name}") String name) {
        this.users = users;
        this.roles = roles;
        this.encoder = encoder;
        this.jdbc = jdbc;
        this.enabled = enabled;
        this.email = email.strip().toLowerCase(Locale.ROOT);
        this.password = password;
        this.name = name.strip();
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        jdbc.update("""
                UPDATE app_users SET is_active = FALSE, updated_at = CURRENT_TIMESTAMP
                WHERE is_active AND lower(email) IN (%s)
                """.formatted(String.join(",", java.util.Collections.nCopies(DemoAccountEmails.DEVELOPMENT.size(), "?"))),
                DemoAccountEmails.DEVELOPMENT.toArray());
        if (!enabled) return;
        if (DemoAccountEmails.RESERVED.contains(email) || email.length() > 255 || !email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") || name.isEmpty() || name.length() > 150
                || password.length() < 16 || !new PasswordValidator().isValid(password, null)) {
            throw new IllegalStateException("Admin bootstrap requires a valid non-demo email, display name and password of at least 16 characters");
        }
        jdbc.execute("SELECT pg_advisory_xact_lock(7211905)");
        if (users.findByEmailIgnoreCase(email).filter(User::isActive)
                .filter(user -> user.getRoles().stream().anyMatch(role -> role.getCode() == RoleCode.ADMIN)).isPresent()) return;
        if (users.existsByEmailIgnoreCase(email) || Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM app_users u JOIN user_roles ur ON ur.user_id = u.id
                JOIN roles r ON r.id = ur.role_id WHERE u.is_active AND r.code = 'ADMIN')
                """, Boolean.class))) {
            throw new IllegalStateException("Admin bootstrap can only create the first administrator with an unused email");
        }
        var admin = roles.findByCode(RoleCode.ADMIN).orElseThrow();
        users.saveAndFlush(new User(email, encoder.encode(password), name, Set.of(admin)));
    }
}
