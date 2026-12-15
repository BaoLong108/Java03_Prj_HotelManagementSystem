package com.hotelpms.booking.checkin;

import com.hotelpms.booking.entity.Booking;
import com.hotelpms.booking.entity.BookingStatus;
import com.hotelpms.booking.repository.BookingRepository;
import com.hotelpms.booking.service.BookingService;
import com.hotelpms.booking.service.RoomAllocationService;
import com.hotelpms.payment.entity.PaymentStatus;
import com.hotelpms.payment.repository.PaymentAttemptRepository;
import com.hotelpms.shared.api.ApiException;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class QuickCheckInService {
    private final BookingRepository bookings;
    private final PaymentAttemptRepository payments;
    private final CheckInPass passes;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final RoomAllocationService rooms;

    QuickCheckInService(BookingRepository bookings, PaymentAttemptRepository payments, CheckInPass passes, JdbcTemplate jdbc,
            Clock clock, RoomAllocationService rooms) {
        this.clock = clock;
        this.rooms = rooms;
        this.bookings = bookings;
        this.payments = payments;
        this.passes = passes;
        this.jdbc = jdbc;
    }

    record Input(@Size(max = 80) String qrToken, @Size(max = 30) String bookingCode, @Size(max = 500) String reason) {}
    enum State { READY, EARLY, TOO_EARLY, OCCUPIED, BLOCKED, CHECKED_IN, CHECKED_OUT, UNPAID, CLOSED, CANCELLED, EXPIRED }
    record Pass(State state, String qrToken, Instant checkedInAt, Instant checkedOutAt) {}
    record Detail(String bookingCode, String customerName, String roomTypeName, String roomNumber, int guestCount,
                  Instant startAt, Instant endAt, BookingStatus bookingStatus, PaymentStatus paymentStatus,
                  State state, Instant checkedInAt, Instant checkedOutAt, boolean late) {}
    private record Visit(Instant arrival, Instant departure) {}
    private record GuestRoom(String name, String type, String number) {}

    Instant checkedInAt(long bookingId) {
        return visit(bookingId).arrival();
    }

    private Visit visit(long id) {
        return jdbc.query("SELECT checked_in_at, checked_out_at FROM booking_check_ins WHERE booking_id = ?",
                (rs, row) -> new Visit(rs.getTimestamp(1).toInstant(),
                        rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant()), id)
                .stream().findFirst().orElse(new Visit(null, null));
    }

    Pass customerPass(Booking booking, boolean paid, Instant now) {
        var visit = visit(booking.getId());
        var state = state(booking, paid, visit, now);
        boolean issue = state == State.READY || state == State.EARLY || state == State.TOO_EARLY;
        return new Pass(state, issue ? passes.issue(booking) : null, visit.arrival(), visit.departure());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail lookup(Input input) {
        var booking = resolve(input, false);
        return detail(booking, payment(booking), visit(booking.getId()), clock.instant());
    }

    @Transactional
    public Detail confirm(Input input, long actor) {
        // Serialize with payment, pre-arrival requests and scheduled completion. Never trust a prior scan.
        var booking = resolve(input, true);
        rooms.lockPhysicalRoom(booking.getPhysicalRoomId());
        var payment = payment(booking);
        var now = clock.instant();
        var state = deskState(booking, payment, visit(booking.getId()), now);
        if (state == State.CHECKED_IN || state == State.CHECKED_OUT) throw duplicate();
        if (state == State.OCCUPIED) throw new ApiException(HttpStatus.CONFLICT, "ROOM_OCCUPIED",
                "Khách trước chưa trả phòng. Hãy hoàn tất trả phòng trước khi giao phòng.");
        if (state != State.READY && state != State.EARLY) throw new ApiException(HttpStatus.CONFLICT, "CHECK_IN_" + state,
                "Chưa thể nhận phòng. Vui lòng kiểm tra lại thời gian, đặt phòng và thanh toán.");
        String early = state == State.EARLY ? requireReason(input.reason(), "nhận phòng sớm") : null;
        int created = jdbc.update("""
                INSERT INTO booking_check_ins (booking_id, physical_room_id, checked_in_by, checked_in_at, source, early_reason)
                VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (booking_id) DO NOTHING
                """, booking.getId(), booking.getPhysicalRoomId(), actor, Timestamp.from(now),
                input.qrToken() == null ? "MANUAL" : "QR", early);
        if (created != 1) throw duplicate();
        jdbc.update("""
                UPDATE check_in_requests SET status = 'INVALIDATED', updated_at = ?
                WHERE booking_id = ? AND status = 'PENDING'
                """, Timestamp.from(now), booking.getId());
        return detail(booking, payment, new Visit(now, null), now);
    }

    @Transactional
    public Detail checkOut(String code, String reason, long actor) {
        var booking = resolve(new Input(null, code, null), true);
        rooms.lockPhysicalRoom(booking.getPhysicalRoomId());
        var visit = visit(booking.getId());
        var now = clock.instant();
        if (visit.arrival() == null || visit.departure() != null || now.isBefore(visit.arrival())) {
            throw new ApiException(HttpStatus.CONFLICT, "NO_OPEN_STAY", "Khách chưa nhận phòng hoặc đã trả phòng.");
        }
        String late = now.isAfter(booking.getEndAt()) ? requireReason(reason, "trả phòng trễ") : null;
        jdbc.update("""
                UPDATE booking_check_ins SET checked_out_at = ?, checked_out_by = ?, late_reason = ?
                WHERE booking_id = ? AND checked_out_at IS NULL
                """, Timestamp.from(now), actor, late, booking.getId());
        return detail(booking, payment(booking), new Visit(visit.arrival(), now), now);
    }

    private static String requireReason(String reason, String action) {
        if (reason == null || reason.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "REASON_REQUIRED", "Vui lòng ghi rõ lý do " + action + ".");
        }
        return reason.strip();
    }

    private Booking resolve(Input input, boolean lock) {
        if ((input.qrToken() == null) == (input.bookingCode() == null)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CHECK_IN_INPUT", "Cung cấp một mã QR hoặc một mã đặt phòng.");
        }
        if (input.qrToken() != null) {
            long id = passes.readId(input.qrToken());
            var booking = (lock ? bookings.findByIdForUpdate(id) : bookings.findById(id)).orElseThrow(CheckInPass::invalid);
            passes.verify(input.qrToken(), booking);
            return booking;
        }
        String code = input.bookingCode().strip().toUpperCase(Locale.ROOT);
        if (!code.matches("[A-Z0-9_-]{1,30}")) throw new ApiException(HttpStatus.BAD_REQUEST,
                "INVALID_BOOKING_CODE", "Mã đặt phòng không hợp lệ.");
        return (lock ? bookings.findByBookingCodeForUpdate(code) : bookings.findByBookingCode(code))
                .orElseThrow(CheckInService::bookingNotFound);
    }

    private PaymentStatus payment(Booking booking) {
        if (payments.existsByBookingIdAndStatus(booking.getId(), PaymentStatus.SUCCEEDED)) return PaymentStatus.SUCCEEDED;
        return payments.findFirstByBookingIdOrderByCreatedAtDescIdDesc(booking.getId())
                .map(attempt -> attempt.getStatus()).orElse(null);
    }

    private Detail detail(Booking booking, PaymentStatus payment, Visit visit, Instant now) {
        var guest = jdbc.queryForObject("""
                SELECT u.full_name, t.name, r.room_number FROM app_users u
                CROSS JOIN physical_rooms r JOIN room_types t ON t.id = r.room_type_id
                WHERE u.id = ? AND r.id = ?
                """, (rs, row) -> new GuestRoom(rs.getString(1), rs.getString(2), rs.getString(3)),
                booking.getCustomerId(), booking.getPhysicalRoomId());
        return new Detail(booking.getBookingCode(), guest.name(), guest.type(), guest.number(), booking.getGuestCount(),
                booking.getStartAt(), booking.getEndAt(), booking.getStatus(), payment,
                deskState(booking, payment, visit, now), visit.arrival(), visit.departure(),
                visit.arrival() != null && visit.departure() == null && now.isAfter(booking.getEndAt()));
    }

    private State deskState(Booking booking, PaymentStatus payment, Visit visit, Instant now) {
        var state = state(booking, payment == PaymentStatus.SUCCEEDED, visit, now);
        if (state != State.READY && state != State.EARLY) return state;
        long room = booking.getPhysicalRoomId();
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM booking_check_ins WHERE physical_room_id=? AND checked_out_at IS NULL)
                """, Boolean.class, room))) return State.OCCUPIED;
        // Early arrival must not consume another reservation or a maintenance window.
        var start = Timestamp.from(booking.getStartAt());
        var current = Timestamp.from(now);
        if (state == State.EARLY && Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM room_blocks WHERE physical_room_id=? AND released_at IS NULL
                    AND start_at < ? AND end_at > ?)
                OR EXISTS (SELECT 1 FROM bookings b WHERE b.physical_room_id=? AND b.id<>?
                    AND b.start_at < ? AND b.end_at > ?
                    AND (b.status='CONFIRMED' OR (b.status='PENDING_PAYMENT' AND b.hold_expires_at > ?))
                    AND NOT EXISTS (SELECT 1 FROM booking_check_ins c WHERE c.booking_id=b.id AND c.checked_out_at IS NOT NULL))
                """, Boolean.class, room, start, current, room, booking.getId(), start, current, current))) return State.BLOCKED;
        return state;
    }

    private static State state(Booking booking, boolean paid, Visit visit, Instant now) {
        if (visit.departure() != null) return State.CHECKED_OUT;
        if (visit.arrival() != null) return State.CHECKED_IN;
        if (booking.getStatus() == BookingStatus.CANCELLED) return State.CANCELLED;
        if (booking.getStatus() == BookingStatus.EXPIRED ||
                (booking.getStatus() == BookingStatus.PENDING_PAYMENT && !booking.isHoldActive(now))) return State.EXPIRED;
        if (booking.getStatus() == BookingStatus.COMPLETED || !now.isBefore(booking.getEndAt())) return State.CLOSED;
        if (booking.getStatus() != BookingStatus.CONFIRMED || !paid) return State.UNPAID;
        if (now.atZone(BookingService.HOTEL_ZONE).toLocalDate().isBefore(
                booking.getStartAt().atZone(BookingService.HOTEL_ZONE).toLocalDate())) return State.TOO_EARLY;
        return now.isBefore(booking.getStartAt()) ? State.EARLY : State.READY;
    }

    private static ApiException duplicate() {
        return new ApiException(HttpStatus.CONFLICT, "ALREADY_CHECKED_IN", "Khách đã nhận phòng cho đặt phòng này.");
    }
}
