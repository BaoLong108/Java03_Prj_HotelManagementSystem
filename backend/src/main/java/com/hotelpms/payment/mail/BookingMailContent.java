package com.hotelpms.payment.mail;

import static com.hotelpms.booking.service.BookingService.HOTEL_ZONE;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import com.hotelpms.booking.entity.Booking;
import com.hotelpms.payment.entity.PaymentAttempt;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.web.util.HtmlUtils;

final class BookingMailContent {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy").withZone(HOTEL_ZONE);

    private BookingMailContent() {}

    static byte[] png(String token) throws Exception {
        var matrix = new QRCodeWriter().encode(token, BarcodeFormat.QR_CODE, 420, 420);
        var image = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) image.setRGB(x, y, matrix.get(x, y) ? 0 : 0xffffff);
        }
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    static void compose(MimeMessageHelper helper, Booking b, String name, String room,
                        PaymentAttempt payment, byte[] qr, byte[] pdf) throws jakarta.mail.MessagingException {
        String method = switch (payment.getProvider()) {
            case VNPAY -> "VNPay";
            case DEMO -> "Thanh toán mô phỏng (DEMO)";
            case ZERO_PAYABLE -> "Ưu đãi thanh toán toàn bộ, không trừ tiền";
        };
        String code = b.getBookingCode();
        String reference = payment.getProviderTransactionId();
        String buffet = b.getBuffetGuests() == 0 ? "" :
                "Buffet sáng: %d người × %d buổi × %s = %s\nNgày dùng buffet: %s\n".formatted(
                        b.getBuffetGuests(), b.getBuffetDates().size(), money(b.getBuffetUnitPrice()), money(b.getBuffetAmount()),
                        String.join(", ", b.getBuffetDates().stream().map(DateTimeFormatter.ofPattern("dd/MM/yyyy")::format).toList()));
        String details = """
                Mã đặt phòng: %s
                Hạng phòng: %s · %d khách
                Nhận phòng: %s
                Trả phòng: %s
                Giờ Việt Nam (UTC+7)

                Giá phòng: %s
                Giảm theo hạng: %s
                %sGiảm bằng voucher: %s
                Đã thanh toán: %s
                Phương thức: %s
                Mã thanh toán: #%d%s
                Thời điểm thanh toán: %s
                """.formatted(code, room, b.getGuestCount(), TIME.format(b.getStartAt()), TIME.format(b.getEndAt()),
                money(b.getBaseAmount()), money(b.getDiscountAmount()), buffet, money(b.getVoucherDiscountAmount()),
                money(payment.getRequestedAmount()), method, payment.getId(),
                reference == null || reference.isBlank() ? "" : " · " + reference, TIME.format(payment.getSucceededAt()));
        String greeting = "Chào " + name + ", SmartHotel đã xác nhận đặt phòng của bạn.";
        String instructions = "Vui lòng xuất trình mã QR và giấy tờ tùy thân tại lễ tân vào ngày nhận phòng. "
                + "Nếu ảnh không hiện, hãy mở PDF đính kèm. Không chia sẻ mã QR với người khác.";
        String html = """
                <div lang="vi" style="max-width:560px;margin:auto;font:16px/1.6 Arial,sans-serif;color:#193840">
                  <div style="background:#193840;color:white;padding:18px 24px;font-size:21px">SmartHotel</div>
                  <div style="padding:20px;border:1px solid #dae3dc">
                    <h2>Đặt phòng thành công</h2><p>%s</p>
                    <div style="background:#f2f6f4;padding:16px">%s</div>
                    <h3 style="text-align:center">Mã QR nhận phòng</h3>
                    <img src="cid:arrival-qr" width="224" height="224" alt="QR nhận phòng trong PDF đính kèm"
                         style="display:block;margin:auto;max-width:100%%;height:auto">
                    <p>%s</p>
                  </div>
                </div>
                """.formatted(HtmlUtils.htmlEscape(greeting), HtmlUtils.htmlEscape(details).replace("\n", "<br>"), instructions);
        helper.setSubject("SmartHotel • Xác nhận đặt phòng " + code);
        helper.setText(greeting + "\n\n" + details + "\n" + instructions, html);
        helper.addInline("arrival-qr", new ByteArrayResource(qr), "image/png");
        helper.addAttachment("booking-" + code + ".pdf", new ByteArrayResource(pdf), "application/pdf");
    }

    private static String money(BigDecimal amount) {
        return NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).format(amount) + " VND";
    }
}
