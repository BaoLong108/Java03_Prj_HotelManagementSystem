package com.hotelpms.booking.checkin;

import com.hotelpms.room.entity.Hotel;

import static com.hotelpms.booking.service.BookingService.HOTEL_ZONE;

import com.hotelpms.shared.api.ApiException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class RoomUsageController {
    private static final int SIZE = 20;
    private final NamedParameterJdbcTemplate jdbc;

    private final Clock clock;

    RoomUsageController(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    enum ArrivalType { NORMAL, EARLY }
    enum StayStatus { IN_HOUSE, CHECKED_OUT }
    record Usage(long bookingId, String bookingCode, long customerId, String customerName,
                 long physicalRoomId, String roomNumber, String roomType, Instant startAt, Instant endAt,
                 Instant checkedInAt, long checkedInBy, String arrivalStaff, String source, String type,
                 String earlyReasonCode, String explanation, Instant checkedOutAt, Long checkedOutBy,
                 String departureStaff, String lateReason, StayStatus status) {}
    record Page(List<Usage> items, int page, boolean hasNext) {}

    @GetMapping("/api/v1/admin/rooms/usage-history")
    @Transactional(readOnly = true)
    Page history(@RequestParam(required = false) Hotel hotelCode,
                 @RequestParam(required = false) Long roomId,
                 @RequestParam(defaultValue = "") String room,
                 @RequestParam(defaultValue = "") String customer,
                 @RequestParam(defaultValue = "") String booking,
                 @RequestParam(defaultValue = "") String employee,
                 @RequestParam(required = false) LocalDate date,
                 @RequestParam(required = false) ArrivalType type,
                 @RequestParam(required = false) StayStatus status,
                 @RequestParam(defaultValue = "0") int page) {
        if (page < 0 || (roomId != null && roomId < 1))
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_FILTER", "Bộ lọc lịch sử không hợp lệ.");
        var params = new MapSqlParameterSource().addValue("limit", SIZE + 1).addValue("offset", (long) page * SIZE);
        var sql = new StringBuilder("""
                SELECT c.*, b.booking_code, b.customer_id, u.full_name AS customer_name, t.name AS room_type,
                       a.full_name AS arrival_staff, d.full_name AS departure_staff
                FROM booking_check_ins c
                JOIN bookings b ON b.id=c.booking_id
                JOIN room_types t ON t.id=b.room_type_id
                JOIN app_users u ON u.id=b.customer_id
                JOIN app_users a ON a.id=c.checked_in_by
                LEFT JOIN app_users d ON d.id=c.checked_out_by
                WHERE TRUE
                """);
        if (hotelCode != null) {
            sql.append(" AND t.hotel_code=:hotel");
            params.addValue("hotel", hotelCode.name());
        }
        if (roomId != null) {
            sql.append(" AND c.physical_room_id=:roomId");
            params.addValue("roomId", roomId);
        }
        if (!room.isBlank()) {
            sql.append(" AND lower(c.room_number_at_check_in)=lower(:room)");
            params.addValue("room", room.strip());
        }
        if (!booking.isBlank()) {
            sql.append(" AND (strpos(lower(b.booking_code),lower(:booking))>0 OR CAST(b.id AS text)=:booking)");
            params.addValue("booking", booking.strip());
        }
        if (!customer.isBlank()) {
            sql.append(" AND (strpos(lower(u.full_name),lower(:customer))>0 OR CAST(u.id AS text)=:customer)");
            params.addValue("customer", customer.strip());
        }
        if (!employee.isBlank()) {
            sql.append("""
                     AND (strpos(lower(a.full_name),lower(:employee))>0 OR CAST(a.id AS text)=:employee
                       OR strpos(lower(d.full_name),lower(:employee))>0 OR CAST(d.id AS text)=:employee)
                    """);
            params.addValue("employee", employee.strip());
        }
        if (date != null) {
            if (date.isAfter(LocalDate.ofInstant(clock.instant(), HOTEL_ZONE))) return new Page(List.of(), page, false);
            sql.append(" AND c.checked_in_at < :until AND (c.checked_out_at IS NULL OR c.checked_out_at >= :since)");
            params.addValue("since", Timestamp.from(date.atStartOfDay(HOTEL_ZONE).toInstant()))
                  .addValue("until", Timestamp.from(date.plusDays(1).atStartOfDay(HOTEL_ZONE).toInstant()));
        }
        if (type != null) {
            sql.append(" AND c.check_in_type=:type");
            params.addValue("type", type.name());
        }
        if (status != null)
            sql.append(status == StayStatus.IN_HOUSE ? " AND c.checked_out_at IS NULL" : " AND c.checked_out_at IS NOT NULL");
        sql.append(" ORDER BY c.checked_in_at DESC, c.booking_id DESC LIMIT :limit OFFSET :offset");
        var items = jdbc.query(sql.toString(), params, (rs, i) -> {
            var out = rs.getTimestamp("checked_out_at");
            return new Usage(rs.getLong("booking_id"), rs.getString("booking_code"), rs.getLong("customer_id"),
                    rs.getString("customer_name"), rs.getLong("physical_room_id"), rs.getString("room_number_at_check_in"),
                    rs.getString("room_type"), rs.getTimestamp("scheduled_in_at").toInstant(),
                    rs.getTimestamp("scheduled_out_at").toInstant(), rs.getTimestamp("checked_in_at").toInstant(),
                    rs.getLong("checked_in_by"), rs.getString("arrival_staff"), rs.getString("source"),
                    rs.getString("check_in_type"), rs.getString("early_reason_code"), rs.getString("early_reason"),
                    out == null ? null : out.toInstant(), rs.getObject("checked_out_by", Long.class),
                    rs.getString("departure_staff"), rs.getString("late_reason"),
                    out == null ? StayStatus.IN_HOUSE : StayStatus.CHECKED_OUT);
        });
        return new Page(items.subList(0, Math.min(SIZE, items.size())), page, items.size() > SIZE);
    }
}
