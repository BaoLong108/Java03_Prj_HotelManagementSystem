package com.hotelpms.payment.vnpay;

import com.hotelpms.shared.api.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/payment-reconciliation")
class AdminPaymentReconciliation {
    private static final int PAGE_SIZE = 25;
    private final JdbcTemplate jdbc;

    AdminPaymentReconciliation(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    record Item(long attemptId, String bookingCode, String reference, String gatewayTransactionId,
            BigDecimal amount, String bookingStatus, Instant receivedAt,
            String note, Long resolvedBy, Instant resolvedAt) {}
    record Page(List<Item> items, boolean hasNext) {}
    record Resolution(@NotBlank @Size(max = 600) String note) {}

    @GetMapping
    Page list(@RequestParam(defaultValue = "false") boolean resolved,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page) {
        var items = jdbc.query("""
                SELECT p.id, b.booking_code, c.reference, c.provider_transaction_id, p.requested_amount,
                       b.status, c.received_at, n.note, n.actor_id, n.created_at AS resolved_at
                FROM vnpay_checkouts c JOIN payment_attempts p ON p.id = c.payment_attempt_id
                JOIN bookings b ON b.id = p.booking_id
                LEFT JOIN vnpay_reconciliation_notes n ON n.payment_attempt_id = p.id
                WHERE c.outcome = 'REVIEW_REQUIRED' AND (n.payment_attempt_id IS NOT NULL) = ?
                UNION ALL
                SELECT f.id,b.booking_code,f.reference,f.provider_transaction_id,f.amount,
                       b.status,f.received_at,f.resolution_note,f.resolved_by,f.resolved_at
                FROM folio_payments f JOIN bookings b ON b.id=f.booking_id
                WHERE f.status='REVIEW_REQUIRED' AND (f.resolved_at IS NOT NULL) = ?
                ORDER BY received_at DESC NULLS LAST, id DESC, reference LIMIT ? OFFSET ?
                """, (rs, n) -> new Item(rs.getLong("id"), rs.getString("booking_code"), rs.getString("reference"),
                rs.getString("provider_transaction_id"), rs.getBigDecimal("requested_amount"), rs.getString("status"),
                instant(rs.getTimestamp("received_at")), rs.getString("note"),
                rs.getObject("actor_id", Long.class), instant(rs.getTimestamp("resolved_at"))),
                resolved, resolved, PAGE_SIZE + 1, (long) page * PAGE_SIZE);
        return new Page(items.stream().limit(PAGE_SIZE).toList(), items.size() > PAGE_SIZE);
    }

    @PostMapping("/services/{id}/resolve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resolveServices(@PathVariable long id, @Valid @RequestBody Resolution body, @AuthenticationPrincipal Jwt jwt) {
        if (jdbc.update("""
                UPDATE folio_payments SET resolution_note=?,resolved_by=?,resolved_at=CURRENT_TIMESTAMP
                WHERE id=? AND status='REVIEW_REQUIRED' AND resolved_at IS NULL
                """,body.note().strip(),Long.parseLong(jwt.getSubject()),id)!=1) {
            throw new ApiException(HttpStatus.CONFLICT,"RECONCILIATION_NOT_OPEN","Không còn giao dịch cần đối soát.");
        }
    }

    @PostMapping("/{id}/resolve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resolve(@PathVariable long id, @Valid @RequestBody Resolution resolution, @AuthenticationPrincipal Jwt jwt) {
        int inserted = jdbc.update("""
                INSERT INTO vnpay_reconciliation_notes (payment_attempt_id, actor_id, note)
                SELECT payment_attempt_id, ?, ? FROM vnpay_checkouts
                WHERE payment_attempt_id = ? AND outcome = 'REVIEW_REQUIRED'
                ON CONFLICT (payment_attempt_id) DO NOTHING
                """, Long.parseLong(jwt.getSubject()), resolution.note().strip(), id);
        if (inserted == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "RECONCILIATION_NOT_OPEN",
                    "Giao dịch đã được đối soát hoặc không còn chờ xử lý.");
        }
    }

    private static Instant instant(Timestamp value) { return value == null ? null : value.toInstant(); }
}
