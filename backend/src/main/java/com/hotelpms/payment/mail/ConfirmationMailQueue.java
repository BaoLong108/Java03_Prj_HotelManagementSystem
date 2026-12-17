package com.hotelpms.payment.mail;

import com.hotelpms.shared.api.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConfirmationMailQueue {
    private final JdbcTemplate jdbc;
    private final boolean enabled;

    public ConfirmationMailQueue(JdbcTemplate jdbc, @Value("${app.confirmation-mail.enabled:false}") boolean enabled) {
        this.jdbc = jdbc;
        this.enabled = enabled;
    }

    public enum State { DISABLED, AVAILABLE, PENDING, RETRYING, FAILED, SENT }

    public State status(long bookingId) {
        if (!enabled) return State.DISABLED;
        return jdbc.query("""
                SELECT status, attempts, recipient_email IS NULL AS legacy
                FROM booking_confirmation_mail WHERE booking_id=?
                """, (rs, i) -> {
            if ("SENT".equals(rs.getString("status"))) return State.SENT;
            if (rs.getBoolean("legacy")) return State.AVAILABLE;
            if ("FAILED".equals(rs.getString("status"))) return rs.getInt("attempts") < 5 ? State.RETRYING : State.FAILED;
            return State.PENDING;
        }, bookingId).stream().findFirst().orElse(null);
    }

    // Only the owner can opt an older, unaddressed confirmation into delivery, once.
    @Transactional
    public void request(String bookingCode, long userId) {
        if (!enabled) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MAIL_DISABLED", "Chưa bật gửi email.");
        int count = jdbc.update("""
                UPDATE booking_confirmation_mail q SET recipient_email=COALESCE(p.notification_email,u.email),
                    status='PENDING', attempts=0, next_attempt_at=now()
                FROM bookings b JOIN app_users u ON u.id=b.customer_id JOIN customer_profiles p ON p.user_id=u.id
                WHERE q.booking_id=b.id AND q.recipient_email IS NULL AND q.status<>'SENT'
                    AND b.booking_code=? AND b.customer_id=? AND b.status='CONFIRMED' AND b.end_at>now()
                    AND NOT EXISTS (SELECT 1 FROM booking_check_ins c WHERE c.booking_id=b.id)
                    AND EXISTS (SELECT 1 FROM payment_attempts a WHERE a.booking_id=b.id AND a.status='SUCCEEDED'
                        AND a.requested_amount=b.payable_amount AND a.succeeded_at IS NOT NULL)
                """, bookingCode, userId);
        if (count == 0) throw new ApiException(HttpStatus.CONFLICT, "MAIL_NOT_AVAILABLE",
                "Đặt phòng không đủ điều kiện hoặc thư đã được yêu cầu.");
    }
}
