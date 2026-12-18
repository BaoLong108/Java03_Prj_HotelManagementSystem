package com.hotelpms.auth.service;

import com.hotelpms.auth.entity.DemoAccountEmails;
import com.hotelpms.auth.entity.RoleCode;
import com.hotelpms.auth.entity.User;
import com.hotelpms.auth.repository.RoleRepository;
import com.hotelpms.auth.repository.UserRepository;
import com.hotelpms.shared.api.ApiException;
import com.hotelpms.room.entity.Hotel;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StaffAccounts {
    private static final int PAGE_SIZE = 25;
    private static final Set<RoleCode> MANAGED_ROLES = Set.of(RoleCode.STAFF, RoleCode.CSKH);
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwords;
    private final JdbcTemplate jdbc;

    StaffAccounts(UserRepository users, RoleRepository roles, PasswordEncoder passwords, JdbcTemplate jdbc) {
        this.users = users;
        this.roles = roles;
        this.passwords = passwords;
        this.jdbc = jdbc;
    }

    public record Account(long id, String email, String fullName, boolean active, Hotel hotelCode, RoleCode role) {}
    public record Event(long id, long staffId, String staffEmail, String actorEmail, String action, Instant at) {}
    public record Results<T>(List<T> items, boolean hasNext) {}

    @Transactional(readOnly = true)
    public Results<Account> list(int page) {
        var staff = users.listSingleRoleAccounts(MANAGED_ROLES, DemoAccountEmails.RESERVED, PageRequest.of(page, PAGE_SIZE));
        return new Results<>(staff.getContent().stream().map(StaffAccounts::account).toList(), staff.hasNext());
    }

    @Transactional(readOnly = true)
    public Results<Event> audit(int page) {
        var events = jdbc.query("""
                SELECT e.id, e.staff_id, s.email AS staff_email, a.email AS actor_email, e.action, e.created_at
                FROM staff_account_events e JOIN app_users s ON s.id = e.staff_id JOIN app_users a ON a.id = e.actor_id
                ORDER BY e.id DESC LIMIT ? OFFSET ?
                """, (rs, n) -> new Event(rs.getLong("id"), rs.getLong("staff_id"), rs.getString("staff_email"),
                rs.getString("actor_email"), rs.getString("action"), rs.getTimestamp("created_at").toInstant()),
                PAGE_SIZE + 1, (long) page * PAGE_SIZE);
        return new Results<>(events.stream().limit(PAGE_SIZE).toList(), events.size() > PAGE_SIZE);
    }

    @Transactional
    public Account create(String email, String fullName, String password, Hotel hotelCode, RoleCode requestedRole, long actorId) {
        RoleCode code = requestedRole == null ? RoleCode.STAFF : requestedRole;
        if (!MANAGED_ROLES.contains(code) || (code == RoleCode.CSKH && hotelCode != null)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STAFF_ROLE", "Vai trò hoặc cơ sở phụ trách không hợp lệ.");
        }
        String normalizedEmail = email.strip().toLowerCase(Locale.ROOT);
        if (DemoAccountEmails.RESERVED.contains(normalizedEmail)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RESERVED_STAFF_EMAIL", "Địa chỉ này dành cho tài khoản mẫu.");
        }
        if (users.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS", "Email đã được đăng ký");
        }
        var role = roles.findByCode(code).orElseThrow();
        var staff = new User(normalizedEmail, passwords.encode(password), fullName.strip(), Set.of(role));
        if (hotelCode != null) staff.assignHotel(hotelCode);
        users.saveAndFlush(staff);
        event(staff, actorId, "CREATED");
        return account(staff);
    }

    @Transactional
    public Account setActive(long id, boolean active, long actorId) {
        var staff = users.lockAccount(id)
                .filter(user -> !DemoAccountEmails.RESERVED.contains(user.getEmail().toLowerCase(Locale.ROOT)))
                .filter(user -> user.getRoles().size() == 1 && MANAGED_ROLES.contains(user.getRoles().iterator().next().getCode()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "STAFF_NOT_FOUND", "Không tìm thấy tài khoản nhân viên"));
        if (staff.isActive() != active) {
            staff.setActive(active);
            if (!active && staff.getRoles().iterator().next().getCode() == RoleCode.CSKH) {
                jdbc.update("""
                    UPDATE support_conversations SET status='WAITING_STAFF', assigned_staff_id=NULL,
                        accepted_at=NULL, staff_read_id=0, updated_at=now()
                    WHERE assigned_staff_id=? AND status='STAFF_ACTIVE'
                    """, id);
            }
            event(staff, actorId, active ? "UNLOCKED" : "LOCKED");
        }
        return account(staff);
    }

    private void event(User staff, long actorId, String action) {
        jdbc.update("INSERT INTO staff_account_events (staff_id, actor_id, action) VALUES (?, ?, ?)",
                staff.getId(), actorId, action);
    }

    private static Account account(User user) {
        return new Account(user.getId(), user.getEmail(), user.getFullName(), user.isActive(), user.getStaffHotelCode(),
                user.getRoles().iterator().next().getCode());
    }
}
