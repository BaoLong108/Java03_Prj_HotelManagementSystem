package com.hotelpms.booking.checkin;

import com.hotelpms.booking.entity.Booking;
import com.hotelpms.shared.api.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public final class CheckInPass {
    private static final Pattern FORMAT = Pattern.compile("SH1[.]([1-9][0-9]{0,18})[.][A-Za-z0-9_-]{43}");
    private final SecretKey key;

    CheckInPass(SecretKey jwtSigningKey, @Value("${app.check-in.signing-secret:}") String secret) {
        // Independent purpose-specific key. A pass is never an authentication token.
        if (!secret.isBlank() && secret.length() < 32) throw new IllegalArgumentException("Check-in secret too short");
        var root = secret.isBlank() ? jwtSigningKey : new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        key = new SecretKeySpec(sign(root, "smarthotel/check-in/v1"), "HmacSHA256");
    }

    public String issue(Booking booking) {
        String prefix = "SH1." + booking.getId() + ".";
        String payload = prefix + booking.getBookingCode() + "|" + booking.getConfirmedAt() + "|" + booking.getEndAt();
        return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(sign(key, payload));
    }

    long readId(String token) {
        var match = FORMAT.matcher(token);
        if (!match.matches()) throw invalid();
        try {
            return Long.parseLong(match.group(1));
        } catch (NumberFormatException outOfRange) {
            throw invalid();
        }
    }

    void verify(String token, Booking booking) {
        if (!MessageDigest.isEqual(issue(booking).getBytes(StandardCharsets.US_ASCII),
                token.getBytes(StandardCharsets.US_ASCII))) throw invalid();
    }

    static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CHECK_IN_QR", "Mã QR không hợp lệ. Hãy mở lại mã trong chi tiết kỳ nghỉ.");
    }

    private static byte[] sign(SecretKey key, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Unable to sign check-in pass", error);
        }
    }
}
