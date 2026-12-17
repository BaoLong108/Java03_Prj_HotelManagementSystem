package com.hotelpms.booking.stay;

import com.hotelpms.room.entity.Hotel;

import com.hotelpms.auth.security.StaffHotel;

import com.hotelpms.shared.api.ApiException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/staff/housekeeping")
class HousekeepingController {
    private final JdbcTemplate jdbc;
    private final Clock clock;

    HousekeepingController(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    record Task(long bookingId, String roomNumber, String roomType, Instant queuedAt, String cleaner, Instant startedAt, boolean mine) {}

    @GetMapping
    List<Task> pending(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) Hotel hotelCode) {
        return jdbc.query("""
                SELECT t.booking_id,r.room_number,rt.name,t.queued_at,u.full_name,t.started_at,t.started_by=?
                FROM housekeeping_tasks t JOIN physical_rooms r ON t.physical_room_id=r.id
                JOIN room_types rt ON rt.id=r.room_type_id LEFT JOIN app_users u ON u.id=t.started_by
                WHERE rt.hotel_code=COALESCE(?,rt.hotel_code) AND t.finished_at IS NULL ORDER BY t.queued_at
                """, (r, i) -> new Task(r.getLong(1), r.getString(2), r.getString(3), r.getTimestamp(4).toInstant(),
                r.getString(5), r.getTimestamp(6) == null ? null : r.getTimestamp(6).toInstant(),r.getBoolean(7)),Long.parseLong(jwt.getSubject()), StaffHotel.forListing(hotelCode));
    }

    @PostMapping("/{id}/start")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void start(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        requireHotel(id);
        requireUpdate(jdbc.update("""
                UPDATE housekeeping_tasks SET started_by=?,started_at=?
                WHERE booking_id=? AND started_at IS NULL
                """, Long.parseLong(jwt.getSubject()), Timestamp.from(clock.instant()), id));
    }

    @PostMapping("/{id}/finish")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void finish(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        var actor = Long.parseLong(jwt.getSubject());
        requireHotel(id);
        requireUpdate(jdbc.update("""
                UPDATE housekeeping_tasks SET finished_by=?,finished_at=?
                WHERE booking_id=? AND started_at IS NOT NULL AND finished_at IS NULL
                AND (started_by=? OR EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON ur.role_id=r.id
                    WHERE ur.user_id=? AND r.code='ADMIN'))
                """, actor, Timestamp.from(clock.instant()), id, actor, actor));
    }

    private void requireHotel(long id) {
        String hotel = StaffHotel.current();
        if (hotel != null && !Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM housekeeping_tasks t JOIN physical_rooms r ON r.id=t.physical_room_id
                    JOIN room_types rt ON rt.id=r.room_type_id WHERE t.booking_id=? AND rt.hotel_code=?)
                """, Boolean.class, id, hotel))) throw StaffHotel.denied();
    }

    private static void requireUpdate(int count) {
        if (count != 1) throw new ApiException(HttpStatus.CONFLICT, "TASK_CHANGED",
                "Trạng thái đã thay đổi hoặc phòng do nhân viên khác phụ trách. Hãy tải lại danh sách.");
    }
}
