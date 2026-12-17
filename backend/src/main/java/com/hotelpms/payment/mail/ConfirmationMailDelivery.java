package com.hotelpms.payment.mail;

import com.hotelpms.booking.checkin.CheckInPass;
import com.hotelpms.booking.repository.BookingRepository;
import com.hotelpms.payment.entity.PaymentStatus;
import com.hotelpms.payment.repository.PaymentAttemptRepository;
import com.hotelpms.payment.service.BookingConfirmationService;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "app.confirmation-mail.enabled", havingValue = "true")
public class ConfirmationMailDelivery {
    private final JdbcTemplate jdbc;
    private final JavaMailSender mail;
    private final BookingConfirmationService confirmations;
    private final String from;
    private final BookingRepository bookings;
    private final PaymentAttemptRepository payments;
    private final CheckInPass passes;

    ConfirmationMailDelivery(JdbcTemplate jdbc, JavaMailSender mail, BookingConfirmationService confirmations,
            BookingRepository bookings, PaymentAttemptRepository payments, CheckInPass passes,
            @Value("${app.confirmation-mail.from}") String from) {
        this.jdbc = jdbc; this.mail = mail; this.confirmations = confirmations; this.from = from;
        this.bookings = bookings; this.payments = payments; this.passes = passes;
    }

    @Transactional
    public boolean sendNext() {
        var rows = jdbc.queryForList("""
                SELECT q.booking_id, q.recipient_email, u.full_name, t.name AS room_type
                FROM booking_confirmation_mail q JOIN bookings b ON b.id=q.booking_id
                JOIN app_users u ON u.id=b.customer_id
                JOIN room_types t ON t.id=b.room_type_id
                WHERE q.status<>'SENT' AND q.attempts<5 AND q.next_attempt_at<=now()
                    AND q.recipient_email IS NOT NULL AND u.is_active
                    AND b.status='CONFIRMED' AND b.end_at>now()
                    AND NOT EXISTS (SELECT 1 FROM booking_check_ins c WHERE c.booking_id=b.id)
                    AND EXISTS (SELECT 1 FROM payment_attempts p WHERE p.booking_id=b.id AND p.status='SUCCEEDED'
                        AND p.requested_amount=b.payable_amount AND p.succeeded_at IS NOT NULL)
                ORDER BY q.next_attempt_at, q.booking_id LIMIT 1 FOR UPDATE OF q SKIP LOCKED
                """);
        if (rows.isEmpty()) return false;
        var row = rows.getFirst();
        long id = ((Number) row.get("booking_id")).longValue();
        var booking = bookings.findById(id).orElseThrow();
        var payment = payments.findFirstByBookingIdAndStatusOrderByCreatedAtDesc(id, PaymentStatus.SUCCEEDED).orElseThrow();
        try {
            var message = mail.createMimeMessage();
            var helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo((String) row.get("recipient_email"));
            byte[] png = BookingMailContent.png(passes.issue(booking));
            byte[] pdf = confirmations.pdf(booking.getBookingCode(), booking.getCustomerId(), false, png);
            BookingMailContent.compose(helper, booking, (String) row.get("full_name"),
                    (String) row.get("room_type"), payment, png, pdf);
            mail.send(message);
        } catch (Exception error) {
            org.slf4j.LoggerFactory.getLogger(ConfirmationMailDelivery.class)
                    .warn("Confirmation delivery failed for booking {} ({})", id, error.getClass().getSimpleName());
            jdbc.update("""
                    UPDATE booking_confirmation_mail SET status='FAILED',attempts=attempts+1,next_attempt_at=?
                    WHERE booking_id=?
                    """, Timestamp.from(Instant.now().plusSeconds(300)), id);
            return true;
        }
        jdbc.update("UPDATE booking_confirmation_mail SET status='SENT',attempts=attempts+1,sent_at=now() WHERE booking_id=?", id);
        return true;
    }
}
