package com.hotelpms.report;

import com.hotelpms.room.entity.Hotel;

import com.hotelpms.auth.security.StaffHotel;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DailyBookingService {
    private final JdbcTemplate jdbc;
    public DailyBookingService(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public record Contact(String phoneMasked, String emailMasked) { }
    public record BookingRow(String bookingCode, String status, long roomTypeId, String roomTypeName,
            String roomNumber, Instant startAt, Instant endAt, int guestCount, Instant holdExpiresAt,
            String payableAmount, Contact customer) { }
    public record DailyResult(List<BookingRow> items, int limit, boolean truncated) { }

    public record Dashboard(java.time.LocalDate date, long arrivals, long departures, long activeHolds,
            long pendingCheckIns, long blockedRooms, Long waitingConversations) { }

    public Dashboard dashboard() {
        var now = Instant.now();
        var date = now.atZone(ReportFilters.ZONE).toLocalDate();
        var begin = Timestamp.from(date.atStartOfDay(ReportFilters.ZONE).toInstant());
        var end = Timestamp.from(date.plusDays(1).atStartOfDay(ReportFilters.ZONE).toInstant());
        var current = Timestamp.from(now);
        return jdbc.queryForObject("""
                WITH inventory AS (SELECT id FROM room_types WHERE hotel_code=COALESCE(?,hotel_code))
                SELECT
                    count(*) FILTER (WHERE status IN ('CONFIRMED', 'COMPLETED') AND start_at >= ? AND start_at < ?) AS arrivals,
                    count(*) FILTER (WHERE status IN ('CONFIRMED', 'COMPLETED') AND end_at >= ? AND end_at < ?) AS departures,
                    count(*) FILTER (WHERE status = 'PENDING_PAYMENT' AND hold_expires_at > ?) AS holds,
                    (SELECT count(*) FROM check_in_requests r JOIN bookings b ON b.id = r.booking_id
                     WHERE b.room_type_id IN (SELECT id FROM inventory) AND r.status = 'PENDING' AND b.status = 'CONFIRMED' AND b.end_at > ?) AS pending_checkins,
                    (SELECT count(DISTINCT physical_room_id) FROM room_blocks
                     WHERE physical_room_id IN (SELECT id FROM physical_rooms WHERE room_type_id IN (SELECT id FROM inventory))
                       AND released_at IS NULL AND start_at <= ? AND end_at > ?) AS blocked_rooms,
                    CASE WHEN ? THEN (SELECT count(*) FROM support_conversations WHERE status = 'WAITING_STAFF') END AS waiting_conversations
                FROM bookings WHERE room_type_id IN (SELECT id FROM inventory)
                """, (rs, row) -> new Dashboard(date, rs.getLong("arrivals"), rs.getLong("departures"),
                rs.getLong("holds"), rs.getLong("pending_checkins"), rs.getLong("blocked_rooms"),
                rs.getObject("waiting_conversations", Long.class)), StaffHotel.current(), begin, end, begin, end,
                current, current, current, current, StaffHotel.current() == null);
    }

    static Contact mask(String phone, String email) {
        String digits = Objects.toString(phone, "").replaceAll("[^0-9]", "");
        String address = Objects.toString(email, "");
        int at = address.indexOf('@');
        return new Contact("*******" + digits.substring(Math.max(0, digits.length() - 3)),
                at > 0 ? address.substring(0, 1) + "***" + address.substring(at) : "***");
    }

    public DailyResult daily(String date, String type, String status, Hotel hotelCode) {
        var day = ReportFilters.date(date);
        Long typeId = ReportFilters.id(type);
        String state = ReportFilters.status(status);
        var items = jdbc.query("""
                SELECT b.booking_code, b.status, b.room_type_id, t.name AS room_type_name, r.room_number,
                       b.start_at, b.end_at, b.guest_count, b.hold_expires_at, b.payable_amount,
                       cp.phone_number, u.email
                FROM bookings b JOIN room_types t ON t.id=b.room_type_id
                JOIN physical_rooms r ON r.id=b.physical_room_id
                JOIN customer_profiles cp ON cp.user_id=b.customer_id JOIN app_users u ON u.id=cp.user_id
                WHERE b.start_at < ? AND b.end_at > ? AND t.hotel_code=COALESCE(?,t.hotel_code)
                  AND (?::bigint IS NULL OR b.room_type_id=?) AND (?::text IS NULL OR b.status=?)
                ORDER BY b.start_at, b.id LIMIT 501
                """, (rs, n) -> new BookingRow(rs.getString("booking_code"), rs.getString("status"),
                        rs.getLong("room_type_id"), rs.getString("room_type_name"), rs.getString("room_number"),
                        rs.getTimestamp("start_at").toInstant(), rs.getTimestamp("end_at").toInstant(),
                        rs.getInt("guest_count"), rs.getTimestamp("hold_expires_at").toInstant(),
                        rs.getBigDecimal("payable_amount").toPlainString(), mask(rs.getString("phone_number"), rs.getString("email"))),
                Timestamp.from(day.plusDays(1).atStartOfDay(ReportFilters.ZONE).toInstant()),
                Timestamp.from(day.atStartOfDay(ReportFilters.ZONE).toInstant()), StaffHotel.forListing(hotelCode), typeId, typeId, state, state);
        return new DailyResult(items.stream().limit(500).toList(), 500, items.size() > 500);
    }
}
