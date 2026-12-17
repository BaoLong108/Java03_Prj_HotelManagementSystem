package com.hotelpms.payment.vnpay;

import static com.hotelpms.booking.stay.StayLedger.conflict;
import static com.hotelpms.payment.vnpay.VnpayService.reply;

import com.hotelpms.booking.repository.BookingRepository;
import com.hotelpms.booking.stay.StayLedger;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class FolioPayments {
    private final StayLedger ledger;
    private final BookingRepository bookings;
    private final JdbcTemplate jdbc;
    private final VnpayProperties.Settings config;
    private final Clock clock;

    FolioPayments(StayLedger ledger, BookingRepository bookings, JdbcTemplate jdbc, VnpayProperties.Settings config, Clock clock) {
        this.ledger=ledger;
        this.bookings=bookings;
        this.jdbc=jdbc;
        this.config=config;
        this.clock=clock;
    }

    record Bill(@Positive long amount, @NotEmpty List<Long> lineIds) {}
    record Link(String paymentUrl, Instant expiresAt) {}

    // Compare the actual items shown to the payer, not just the amount.
    private long due(long booking, Bill bill) {
        var lines = jdbc.queryForList("""
                SELECT id FROM stay_orders WHERE booking_id=? AND status='DELIVERED' AND payment_id IS NULL ORDER BY id
                """,Long.class,booking);
        if (!lines.equals(bill.lineIds().stream().sorted().toList()) || bill.amount()!=balance(booking))
            throw conflict("Sổ chi phí đã thay đổi. Hãy tải lại và kiểm tra số tiền.");
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM stay_orders WHERE booking_id=? AND status IN ('REQUESTED','PREPARING'))
                    OR EXISTS(SELECT 1 FROM folio_payments WHERE booking_id=? AND status='REVIEW_REQUIRED' AND resolved_at IS NULL)
                """,Boolean.class,booking,booking))) throw conflict("Cần hoàn tất dịch vụ hoặc đối soát trước khi thu tiền.");
        return bill.amount();
    }

    private long balance(long booking) {
        return jdbc.queryForObject("""
                SELECT coalesce(sum(unit_price*quantity),0) FROM stay_orders
                WHERE booking_id=? AND status='DELIVERED' AND payment_id IS NULL
                """,Long.class,booking);
    }

    private void settle(long booking, long payment) {
        if (jdbc.update("""
                UPDATE stay_orders SET payment_id=? WHERE booking_id=? AND status='DELIVERED' AND payment_id IS NULL
                """,payment,booking)==0) throw conflict("Không còn khoản cần thu.");
    }

    @PostMapping("/staff/operations/{code}/cash")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cash(@PathVariable String code, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Bill bill) {
        long booking = ledger.lockOpen(code,null).getId();
        long amount = due(booking,bill);
        if (pending(booking)!=null) throw conflict("Chờ xác nhận VNPay. Không thu tiền hai lần.");
        var now = Timestamp.from(clock.instant());
        long id = jdbc.queryForObject("""
                INSERT INTO folio_payments(booking_id,reference,amount,method,status,created_at,created_by,received_at)
                VALUES(?,?,?,'CASH','SUCCEEDED',?,?,?) RETURNING id
                """,Long.class,booking,"CASH"+UUID.randomUUID(),amount,now,Long.parseLong(jwt.getSubject()),now);
        settle(booking,id);
    }

    private Link pending(long id) {
        return jdbc.query("SELECT checkout_url,expires_at FROM folio_payments WHERE booking_id=? AND status='PENDING'",
                (r,i)->new Link(r.getString(1),r.getTimestamp(2).toInstant()),id).stream().findFirst().orElse(null);
    }

    @PostMapping("/bookings/{code}/folio/vnpay")
    @Transactional
    public Link pay(@PathVariable String code, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Bill bill,
                    HttpServletRequest request) {
        long actor = Long.parseLong(jwt.getSubject());
        long booking = ledger.lockOpen(code,actor).getId();
        long amount = due(booking,bill);
        if (!config.available() || amount<5000 || amount>9999999999L)
            throw conflict("VNPay không hỗ trợ khoản thu này. Vui lòng thanh toán tại quầy.");
        var now = clock.instant();
        var prior = pending(booking);
        if (prior!=null) {
            if (!prior.expiresAt().isAfter(now)) throw conflict("Giao dịch cần được đối soát tại quầy.");
            return prior;
        }
        var expires = now.plusSeconds(900);
        String ref = "SVC"+UUID.randomUUID().toString().replace("-","");
        String url = VnpayService.paymentUrl(config,ref,code,BigDecimal.valueOf(amount),now,expires,request.getRemoteAddr(),true);
        jdbc.update("""
                INSERT INTO folio_payments(booking_id,reference,amount,method,status,created_at,created_by,checkout_url,expires_at)
                VALUES(?,?,?,'VNPAY','PENDING',?,?,?,?)
                """,booking,ref,amount,Timestamp.from(now),actor,url,Timestamp.from(expires));
        return new Link(url,expires);
    }

    @PostMapping("/admin/folio/{code}/{id}/release")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void releaseUnpaid(@PathVariable String code, @PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        long booking = ledger.lockOpen(code,null).getId();
        var now = Timestamp.from(clock.instant());
        if (jdbc.update("""
                UPDATE folio_payments SET status='FAILED',released_by=?,released_at=?
                WHERE id=? AND booking_id=? AND method='VNPAY' AND status='PENDING' AND expires_at<=?
                """, Long.parseLong(jwt.getSubject()),now,id,booking,now)!=1)
            throw conflict("Chỉ đối soát giao dịch đã hết hạn và chưa nhận phản hồi.");
    }

    boolean usedTransaction(String txn) {
        // A VNPay transaction number can belong to either a room or a service payment, never both.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", (rs, n) -> true, "vnpay:" + txn);
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM folio_payments WHERE provider_transaction_id=?)",Boolean.class,txn));
    }

    // Only called inside the signed, merchant-checked IPN transaction. Never invoked by the browser return URL.
    Map<String,String> receive(Map<String,String> fields) {
        String ref = fields.get("vnp_TxnRef");
        var ids = jdbc.queryForList("SELECT booking_id FROM folio_payments WHERE reference=?", Long.class,ref);
        if (ids.isEmpty()) return reply("01","Order not found");
        long booking = ids.getFirst();
        bookings.findByIdForUpdate(booking).orElseThrow();
        var payment = jdbc.queryForMap("SELECT * FROM folio_payments WHERE reference=? FOR UPDATE",ref);
        long amount = (long) payment.get("amount");
        if (!Long.toString(amount*100).equals(fields.get("vnp_Amount"))) return reply("04","Invalid amount");
        boolean released = payment.get("released_by")!=null && payment.get("received_at")==null;
        if (!released && !"PENDING".equals(payment.get("status"))) return reply("02","Order already confirmed");
        String txn = fields.getOrDefault("vnp_TransactionNo","");
        String response = fields.getOrDefault("vnp_ResponseCode","");
        String status = fields.getOrDefault("vnp_TransactionStatus","");
        boolean success = "00".equals(response) && "00".equals(status);
        if (!txn.matches("[0-9]{1,15}") || !response.matches("[0-9]{2}") || !status.matches("[0-9]{2}")
                || (success && txn.matches("0+"))) return reply("99","Invalid transaction");
        if (txn.matches("0+")) txn=null;
        if (txn!=null && (usedTransaction(txn) || Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM payment_attempts WHERE provider='VNPAY' AND provider_transaction_id=?)
                """,Boolean.class,txn)))) return reply("99","Transaction already assigned");
        long id = (long)payment.get("id");
        String result = "FAILED";
        if (success) {
            if (released || balance(booking)!=amount) result="REVIEW_REQUIRED";
            else {
                settle(booking,id);
                result="SUCCEEDED";
            }
        }
        jdbc.update("""
                UPDATE folio_payments SET status=?,provider_transaction_id=?,response_code=?,transaction_status=?,received_at=?
                WHERE id=?
                """,result,txn,response,status,Timestamp.from(clock.instant()),id);
        return reply("00","Confirm success");
    }
}
