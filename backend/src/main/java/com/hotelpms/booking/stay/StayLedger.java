package com.hotelpms.booking.stay;

import com.hotelpms.booking.entity.Booking;
import com.hotelpms.booking.repository.BookingRepository;
import com.hotelpms.shared.api.ApiException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StayLedger {
    private final BookingRepository bookings;
    private final JdbcTemplate jdbc;

    public StayLedger(BookingRepository bookings, JdbcTemplate jdbc) {
        this.bookings = bookings;
        this.jdbc = jdbc;
    }

    public record Line(long id, String category, String title, long unitPrice, int quantity, String note,
                       String status, Instant createdAt, Long paymentId) {}
    public record Receipt(long id, String reference, String method, long amount, String status, Instant createdAt,
                          Instant expiresAt, Instant receivedAt) {}
    public record Folio(String bookingCode, boolean open, BigDecimal roomPaid, List<Line> lines, List<Receipt> receipts,
                        long serviceTotal, long balance, boolean outstandingOrders, boolean paymentPending,
                        BigDecimal buffetPaid) {}

    private static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND, "STAY_NOT_FOUND", "Không tìm thấy kỳ nghỉ.");
    }

    public static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, "FOLIO_CONFLICT", message);
    }

    // All changes use the same booking lock as front-desk checkout.
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Booking lockOpen(String code, Long owner) {
        var booking = bookings.findByBookingCodeForUpdate(code).orElseThrow(StayLedger::missing);
        bookings.requireHotelAccess(booking);
        if (owner != null && !owner.equals(booking.getCustomerId())) throw missing();
        if (!open(booking.getId())) throw conflict("Kỳ nghỉ đã kết thúc.");
        return booking;
    }

    private boolean open(long id) {
        return jdbc.query("SELECT checked_out_at IS NULL FROM booking_check_ins WHERE booking_id=?",
                (r, i) -> r.getBoolean(1), id).stream().findFirst().orElseThrow(StayLedger::missing);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Folio read(String code, Long owner) {
        var booking = bookings.findByBookingCode(code).orElseThrow(StayLedger::missing);
        bookings.requireHotelAccess(booking);
        if (owner != null && !owner.equals(booking.getCustomerId())) throw missing();
        long id = booking.getId();
        boolean active = open(id);
        var lines = jdbc.query("""
                SELECT id,category,title,unit_price,quantity,note,status,created_at,payment_id
                FROM stay_orders WHERE booking_id=? ORDER BY id DESC
                """, (r,i) -> new Line(r.getLong(1),r.getString(2),r.getString(3),r.getLong(4),r.getInt(5),
                        r.getString(6),r.getString(7),r.getTimestamp(8).toInstant(),r.getObject(9,Long.class)), id);
        var receipts = jdbc.query("""
                SELECT id,method,amount,CASE WHEN resolved_at IS NULL THEN status ELSE 'RESOLVED' END,
                    created_at,expires_at,received_at,reference
                FROM folio_payments WHERE booking_id=? ORDER BY id DESC
                """, (r,i) -> new Receipt(r.getLong(1),r.getString(8),r.getString(2),r.getLong(3),r.getString(4),
                        r.getTimestamp(5).toInstant(), r.getTimestamp(6)==null ? null : r.getTimestamp(6).toInstant(),
                        r.getTimestamp(7)==null ? null : r.getTimestamp(7).toInstant()), id);
        long total=0, due=0;
        boolean waiting=false;
        for (var item : lines) {
            if ("CANCELLED".equals(item.status())) continue;
            if (!"DELIVERED".equals(item.status())) { waiting=true; continue; }
            long amount = item.unitPrice() * item.quantity();
            total += amount;
            if (item.paymentId() == null) due += amount;
        }
        boolean pending = receipts.stream().anyMatch(p -> "PENDING".equals(p.status()) || "REVIEW_REQUIRED".equals(p.status()));
        var roomPaid = booking.getRoomPaidAmount();
        return new Folio(code, active, roomPaid, lines, receipts, total, due, waiting, pending,
                booking.getPayableAmount().subtract(roomPaid));
    }
}
