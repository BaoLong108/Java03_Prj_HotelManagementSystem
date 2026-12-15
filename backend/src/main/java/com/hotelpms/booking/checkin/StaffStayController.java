package com.hotelpms.booking.checkin;

import static com.hotelpms.booking.service.BookingService.HOTEL_ZONE;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/staff/stays")
class StaffStayController {
    private final NamedParameterJdbcTemplate jdbc;
    private final QuickCheckInService service;
    private final Clock clock;

    StaffStayController(NamedParameterJdbcTemplate jdbc, QuickCheckInService service, Clock clock) {
        this.jdbc = jdbc;
        this.service = service;
        this.clock = clock;
    }

    record Departure(@NotBlank @Size(max = 30) String bookingCode, @Size(max = 500) String reason) {}
    record Schedule(LocalDate date, LocalDate today, Instant now, List<Item> items) {}
    record Item(String bookingCode, String customerName, String roomNumber, String roomTypeName, Instant startAt, Instant endAt,
                Instant checkedInAt, String checkedInBy, String earlyReason,
                Instant checkedOutAt, String checkedOutBy, String lateReason) {}

    @PostMapping("/check-out")
    QuickCheckInService.Detail checkOut(@Valid @RequestBody Departure request, @AuthenticationPrincipal Jwt jwt) {
        return service.checkOut(request.bookingCode(), request.reason(), Long.parseLong(jwt.getSubject()));
    }

    @GetMapping
    Schedule day(@RequestParam(required = false) LocalDate date) {
        Instant now = clock.instant();
        LocalDate today = now.atZone(HOTEL_ZONE).toLocalDate();
        LocalDate day = date == null ? today : date;
        var params = new MapSqlParameterSource()
                .addValue("start", Timestamp.from(day.atStartOfDay(HOTEL_ZONE).toInstant()))
                .addValue("end", Timestamp.from(day.plusDays(1).atStartOfDay(HOTEL_ZONE).toInstant()))
                .addValue("today", day.equals(today));
        // Today's desk also needs unresolved visits, even when the planned end was days ago.
        var rows = jdbc.query("""
                SELECT b.booking_code, u.full_name, r.room_number, t.name, b.start_at, b.end_at,
                    c.checked_in_at, a.full_name AS arriving_staff, c.early_reason,
                    c.checked_out_at, d.full_name AS departing_staff, c.late_reason
                FROM bookings b JOIN app_users u ON u.id=b.customer_id
                JOIN physical_rooms r ON r.id=b.physical_room_id JOIN room_types t ON t.id=b.room_type_id
                LEFT JOIN booking_check_ins c ON c.booking_id=b.id
                LEFT JOIN app_users a ON a.id=c.checked_in_by LEFT JOIN app_users d ON d.id=c.checked_out_by
                WHERE (b.status IN ('CONFIRMED','COMPLETED') OR c.booking_id IS NOT NULL)
                    AND ((b.start_at < :end AND b.end_at >= :start)
                        OR (c.checked_in_at >= :start AND c.checked_in_at < :end)
                        OR (c.checked_out_at >= :start AND c.checked_out_at < :end)
                        OR (:today AND c.checked_in_at IS NOT NULL AND c.checked_out_at IS NULL))
                ORDER BY r.room_number, b.start_at, b.id
                """, params, (rs, index) -> new Item(rs.getString("booking_code"), rs.getString("full_name"),
                rs.getString("room_number"), rs.getString("name"), instant(rs,"start_at"), instant(rs,"end_at"),
                instant(rs,"checked_in_at"), rs.getString("arriving_staff"), rs.getString("early_reason"),
                instant(rs,"checked_out_at"), rs.getString("departing_staff"), rs.getString("late_reason")));
        return new Schedule(day, today, now, rows);
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        Timestamp time = row.getTimestamp(column);
        return time == null ? null : time.toInstant();
    }
}
