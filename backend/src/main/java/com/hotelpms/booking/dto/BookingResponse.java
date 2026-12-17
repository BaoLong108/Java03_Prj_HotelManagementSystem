package com.hotelpms.booking.dto;

import static com.hotelpms.booking.service.BookingService.HOTEL_ZONE;

import com.hotelpms.booking.entity.Booking;
import com.hotelpms.booking.entity.BookingStatus;
import com.hotelpms.pricing.dto.NightlyPrice;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

public record BookingResponse(
        Long id,
        String bookingCode,
        Long customerId,
        Long roomTypeId,
        short guestCount,
        Instant startAt,
        Instant endAt,
        Instant holdExpiresAt,
        BookingStatus status,
        BigDecimal baseAmount,
        BigDecimal discountRate,
        BigDecimal discountAmount,
        BigDecimal payableAmount,
        Instant createdAt,
        Instant confirmedAt,
        Instant completedAt,
        Instant cancelledAt,
        Instant expiredAt,
        String voucherCode,
        BigDecimal voucherDiscountAmount,
        BigDecimal afterMembershipAmount,
        BigDecimal basePricePerNight,
        List<NightlyPrice> nightlyRates,
        boolean nightlyBreakdownTruncated,
        Buffet buffet
) {
    public record Buffet(int guests, List<LocalDate> dates, BigDecimal unitPrice, BigDecimal amount) {}

    public static BookingResponse from(Booking booking) {
        var rates = booking.getNightlyRates();
        var firstNight = booking.getStartAt().atZone(HOTEL_ZONE).toLocalDate();
        var checkout = booking.getEndAt().atZone(HOTEL_ZONE).toLocalDate();
        var base = booking.getBasePricePerNight();
        return new BookingResponse(
                booking.getId(),
                booking.getBookingCode(),
                booking.getCustomerId(),
                booking.getRoomTypeId(),
                booking.getGuestCount(),
                booking.getStartAt(),
                booking.getEndAt(),
                booking.getHoldExpiresAt(),
                booking.getStatus(),
                booking.getBaseAmount(),
                booking.getDiscountRate(),
                booking.getDiscountAmount(),
                booking.getPayableAmount(),
                booking.getCreatedAt(),
                booking.getConfirmedAt(),
                booking.getCompletedAt(),
                booking.getCancelledAt(),
                booking.getExpiredAt(),
                booking.getVoucherCode(),
                booking.getVoucherDiscountAmount(),
                booking.getAfterMembershipAmount(),
                base,
                IntStream.range(0, rates.size()).mapToObj(i ->
                        NightlyPrice.of(firstNight.plusDays(i), rates.get(i), base)).toList(),
                !rates.isEmpty() && firstNight.plusDays(rates.size()).isBefore(checkout),
                booking.getBuffetGuests() == 0 ? null : new Buffet(booking.getBuffetGuests(),
                        booking.getBuffetDates(), booking.getBuffetUnitPrice(), booking.getBuffetAmount())
        );
    }
}
