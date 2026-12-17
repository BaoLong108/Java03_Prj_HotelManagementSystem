package com.hotelpms.pricing.service;

import com.hotelpms.loyalty.LoyaltyTier;
import com.hotelpms.pricing.dto.NightlyPrice;
import com.hotelpms.pricing.dto.QuoteRequest;
import com.hotelpms.pricing.dto.QuoteResponse;
import com.hotelpms.pricing.port.LoyaltyPricingPort;
import com.hotelpms.pricing.port.RoomTypePricingPort;
import com.hotelpms.pricing.port.RoomTypePricingPort.RoomTypeInfo;
import com.hotelpms.pricing.repository.RateRuleRepository;
import com.hotelpms.shared.api.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Objects;
import java.util.stream.LongStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tính báo giá theo số đêm, giá loại phòng từ Room, và hạng loyalty.
 *
 * <p>Công thức (VND, {@link BigDecimal}, HALF_UP):
 * <ul>
 *   <li>{@code nights = toLocalDate(endAt) - toLocalDate(startAt)}</li>
 *   <li>{@code baseAmount = sum(effective nightly rates)}</li>
 *   <li>{@code discountAmount = baseAmount × discountRate}</li>
 *   <li>{@code payableAmount = baseAmount - discountAmount}</li>
 * </ul>
 *
 * <p>Giá mỗi đêm không hardcode: luôn lấy từ {@link RoomTypePricingPort}.
 *
 * @author Nguyễn Đình Đạt
 */
@Service
public class QuoteService {

    static final int MONEY_SCALE = 2;
    static final int RATE_SCALE = 4;
    private static final int MAX_BREAKDOWN_NIGHTS = 366;
    private static final BigDecimal BUFFET_UNIT_PRICE = new BigDecimal("200000.00");
    static final RoundingMode MONEY_ROUNDING = RoundingMode.HALF_UP;

    static final BigDecimal RATE_STANDARD = new BigDecimal("0.0000");
    static final BigDecimal RATE_VIP = new BigDecimal("0.1000");
    static final BigDecimal RATE_DIAMOND = new BigDecimal("0.1500");

    private final RoomTypePricingPort roomTypes;
    private final LoyaltyPricingPort loyalty;
    private final RateRuleRepository rateRules;
    private static final ZoneId HOTEL_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public QuoteService(RoomTypePricingPort roomTypes, LoyaltyPricingPort loyalty, RateRuleRepository rateRules) {
        this.roomTypes = roomTypes;
        this.loyalty = loyalty;
        this.rateRules = rateRules;
    }

    /**
     * @param request    tham số quote từ query string
     * @param customerId userId từ JWT; {@code null} nếu Guest chưa đăng nhập
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public QuoteResponse quote(QuoteRequest request, Long customerId) {
        Objects.requireNonNull(request, "request must not be null");
        validateRequest(request);

        RoomTypeInfo roomType = roomTypes.findActiveById(request.roomTypeId());
        if (roomType == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "ROOM_TYPE_NOT_FOUND", "Loại phòng không tồn tại");
        }
        if (request.guestCount() > roomType.maxOccupancy()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "GUEST_COUNT_EXCEEDS_CAPACITY",
                    "Số khách vượt quá sức chứa của loại phòng");
        }

        var firstNight = request.startAt().atZoneSameInstant(HOTEL_ZONE).toLocalDate();
        var checkout = request.endAt().atZoneSameInstant(HOTEL_ZONE).toLocalDate();
        long nights = ChronoUnit.DAYS.between(firstNight, checkout);
        if (nights < 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NIGHTS", "Số đêm tối thiểu là 1");
        }

        LoyaltyTier tier = resolveTier(customerId);
        BigDecimal discountRate = discountRateOf(tier).setScale(RATE_SCALE, MONEY_ROUNDING);
        BigDecimal basePricePerNight = money(roomType.basePricePerNight());
        var rules = rateRules.overlapping(roomType.id(), firstNight, checkout.minusDays(1));
        var stay = NightlyPricing.stay(firstNight, checkout, basePricePerNight, rules);
        BigDecimal baseAmount = money(stay.total());
        BigDecimal discountAmount = money(baseAmount.multiply(discountRate));
        BigDecimal payableAmount = money(baseAmount.subtract(discountAmount));

        return new QuoteResponse(
                roomType.id(),
                nights,
                basePricePerNight,
                baseAmount,
                discountRate,
                discountAmount,
                payableAmount,
                tier.name(),
                LongStream.range(0, Math.min(nights, MAX_BREAKDOWN_NIGHTS)).mapToObj(offset -> {
                    var date = firstNight.plusDays(offset);
                    var rate = stay.adjustments().getOrDefault(date, basePricePerNight);
                    return NightlyPrice.of(date, money(rate), basePricePerNight);
                }).toList(),
                nights > MAX_BREAKDOWN_NIGHTS,
                version(roomType.id(), firstNight, checkout, basePricePerNight, discountRate, stay),
                BUFFET_UNIT_PRICE);
    }

    // A change token, not authority to charge a client-supplied amount. Include all effective
    // nights, even when adjustments cancel each other or the displayed breakdown is truncated.
    private static String version(long roomTypeId, LocalDate from, LocalDate checkout, BigDecimal base,
                                  BigDecimal discountRate, NightlyPricing.Stay stay) {
        StringBuilder prices = new StringBuilder().append(roomTypeId).append('|').append(from).append('|')
                .append(checkout).append('|').append(base).append('|').append(discountRate)
                .append('|').append(BUFFET_UNIT_PRICE);
        stay.adjustments().forEach((date, rate) -> prices.append('|').append(date).append('=').append(money(rate)));
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(prices.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private void validateRequest(QuoteRequest request) {
        if (request.roomTypeId() == null || request.roomTypeId() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "roomTypeId phải là số dương");
        }
        if (request.startAt() == null || request.endAt() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "startAt và endAt không được để trống");
        }
        if (!request.endAt().isAfter(request.startAt())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE", "startAt phải nhỏ hơn endAt");
        }
        if (request.guestCount() < 1 || request.guestCount() > 20) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "guestCount phải từ 1 đến 20");
        }
    }

    private LoyaltyTier resolveTier(Long customerId) {
        if (customerId == null) {
            return LoyaltyTier.STANDARD;
        }
        LoyaltyTier tier = loyalty.findTierByUserId(customerId);
        return tier == null ? LoyaltyTier.STANDARD : tier;
    }

    private static BigDecimal discountRateOf(LoyaltyTier tier) {
        return switch (tier) {
            case STANDARD -> RATE_STANDARD;
            case VIP -> RATE_VIP;
            case DIAMOND -> RATE_DIAMOND;
        };
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(MONEY_SCALE, MONEY_ROUNDING);
    }
}
