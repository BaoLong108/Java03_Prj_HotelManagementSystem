package com.hotelpms.booking.service;

import com.hotelpms.auth.repository.CustomerProfileRepository;
import com.hotelpms.booking.dto.BookingResponse;
import com.hotelpms.booking.dto.CreateBookingRequest;
import com.hotelpms.booking.entity.Booking;
import com.hotelpms.booking.entity.BookingStatus;
import com.hotelpms.booking.repository.BookingRepository;
import com.hotelpms.pricing.dto.NightlyPrice;
import com.hotelpms.pricing.dto.QuoteRequest;
import com.hotelpms.shared.api.ApiException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingService {

    public static final ZoneId HOTEL_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_CODE_FORMAT = DateTimeFormatter.ofPattern("yyMMdd");

    private final BookingRepository bookingRepository;
    private final CustomerProfileRepository customerProfileRepository;
    private final RoomAllocationService roomAllocationService;
    private final BookingLifecycleTransitions lifecycle;
    private final com.hotelpms.pricing.service.QuoteService quotes;
    private final com.hotelpms.payment.repository.PaymentAttemptRepository payments;
    private final com.hotelpms.loyalty.LoyaltyAwardService loyalty;
    private final com.hotelpms.loyalty.VoucherService vouchers;

    public BookingService(
            BookingRepository bookingRepository,
            CustomerProfileRepository customerProfileRepository,
            RoomAllocationService roomAllocationService,
            com.hotelpms.pricing.service.QuoteService quotes,
            com.hotelpms.payment.repository.PaymentAttemptRepository payments, BookingLifecycleTransitions lifecycle,
            com.hotelpms.loyalty.LoyaltyAwardService loyalty,
            com.hotelpms.loyalty.VoucherService vouchers
    ) {
        this.bookingRepository = bookingRepository;
        this.customerProfileRepository = customerProfileRepository;
        this.roomAllocationService = roomAllocationService;
        this.quotes = quotes;
        this.payments = payments;
        this.lifecycle = lifecycle;
        this.loyalty = loyalty;
        this.vouchers = vouchers;
    }

    @Transactional
    public BookingResponse createBooking(Long customerId, CreateBookingRequest request) {
        // 1. Verify customer exists
        if (!customerProfileRepository.existsById(customerId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Hồ sơ khách hàng không tồn tại");
        }

        // 2. Validate time period
        if (request.startAt().compareTo(request.endAt()) >= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PERIOD", "Thời gian nhận phòng phải trước thời gian trả phòng");
        }

        LocalDate checkInDate = request.startAt().atZone(HOTEL_ZONE).toLocalDate();
        LocalDate checkOutDate = request.endAt().atZone(HOTEL_ZONE).toLocalDate();
        long nights = ChronoUnit.DAYS.between(checkInDate, checkOutDate);
        if (nights <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PERIOD", "Kỳ nghỉ phải tối thiểu là 1 đêm");
        }

        var buffet = request.buffet();
        if (buffet != null) {
            if (buffet.guests() < 1 || buffet.guests() > request.guestCount()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BUFFET_GUESTS",
                        "Số người dùng buffet phải từ 1 đến số khách đặt phòng.");
            }
            var dates = buffet.dates();
            if (dates == null || dates.isEmpty() || dates.size() > nights
                    || dates.stream().anyMatch(d -> d == null || !d.isAfter(checkInDate) || d.isAfter(checkOutDate))
                    || dates.stream().distinct().count() != dates.size()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BUFFET_DATES",
                        "Chọn các buổi sáng khác nhau từ ngày sau khi nhận phòng đến ngày trả phòng.");
            }
        }

        // 3. Verify room type exists and active
        var roomType = roomAllocationService.getRoomTypeInfo(request.roomTypeId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ROOM_TYPE_NOT_FOUND", "Loại phòng không tồn tại"));

        if (!roomType.active()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ROOM_TYPE_INACTIVE", "Loại phòng này hiện đang tạm dừng phục vụ");
        }

        if (request.guestCount() > roomType.maxOccupancy()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EXCEEDS_MAX_OCCUPANCY",
                    "Số lượng khách (" + request.guestCount() + ") vượt quá sức chứa tối đa của phòng (" + roomType.maxOccupancy() + " người)"
            );
        }

        // 4. Allocation locks the room type FOR SHARE until commit. Admin rate edits take
        // an exclusive lock on the same row, so price the stay only after allocation.
        Long physicalRoomId = roomAllocationService.findAndLockAvailablePhysicalRoom(
                request.roomTypeId(),
                request.startAt(),
                request.endAt()
        ).orElseThrow(() -> new ApiException(
                HttpStatus.CONFLICT,
                "ROOM_NOT_AVAILABLE",
                "Hạng phòng này đã hết phòng trong khoảng ngày bạn chọn."
        ));

        // 5. Always reprice on the server. Older clients can still book without a version.
        var quote = quotes.quote(new QuoteRequest(request.roomTypeId(),
                request.startAt().atOffset(java.time.ZoneOffset.UTC), request.endAt().atOffset(java.time.ZoneOffset.UTC),
                request.guestCount()), customerId);
        if (request.quoteVersion() != null && !request.quoteVersion().equals(quote.quoteVersion())) {
            throw new ApiException(HttpStatus.CONFLICT, "QUOTE_CHANGED",
                    "Giá phòng hoặc ưu đãi đã thay đổi. Vui lòng xem lại báo giá trước khi giữ phòng.");
        }
        var snapshot = quote.toSnapshot();

        // 6. Generate booking code and 15-minute hold expiration
        String bookingCode = generateBookingCode();
        Instant holdExpiresAt = Instant.now().plus(15, ChronoUnit.MINUTES);

        // 7. Persist booking
        Booking booking = new Booking(
                bookingCode,
                customerId,
                request.roomTypeId(),
                physicalRoomId,
                request.guestCount(),
                request.startAt(),
                request.endAt(),
                holdExpiresAt,
                snapshot.baseAmount(),
                snapshot.discountRate(),
                snapshot.discountAmount(),
                snapshot.payableAmount()
        );
        booking.captureNightlyRates(quote.basePricePerNight(), quote.nightlyRates().stream()
                .map(NightlyPrice::nightlyRate).toList());

        if (buffet != null) {
            booking.captureBuffet(buffet.guests(), buffet.dates(), quote.buffetUnitPrice());
        }
        Booking saved = bookingRepository.save(booking);
        return BookingResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public BookingResponse getBookingByCode(String bookingCode, Long callerUserId, boolean isStaffOrAdmin) {
        Booking booking = bookingRepository.findByBookingCode(bookingCode)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND", "Không tìm thấy đơn đặt phòng"));

        if (isStaffOrAdmin) bookingRepository.requireHotelAccess(booking);
        if (!isStaffOrAdmin && !booking.getCustomerId().equals(callerUserId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền xem đơn đặt phòng này");
        }

        return BookingResponse.from(booking);
    }

    @Transactional(readOnly = true)
    public List<BookingResponse> getCustomerBookings(Long customerId) {
        return bookingRepository.findByCustomerIdOrderByCreatedAtDesc(customerId)
                .stream()
                .map(BookingResponse::from)
                .toList();
    }

    @Transactional
    public BookingResponse cancelBooking(String bookingCode, Long callerUserId, boolean isStaffOrAdmin) {
        Booking booking = bookingRepository.findByBookingCodeForUpdate(bookingCode)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND", "Không tìm thấy đơn đặt phòng"));

        if (isStaffOrAdmin) bookingRepository.requireHotelAccess(booking);
        if (!isStaffOrAdmin && !booking.getCustomerId().equals(callerUserId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền thao tác trên đơn đặt phòng này");
        }

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            return BookingResponse.from(booking);
        }

        if (booking.getStatus() == BookingStatus.EXPIRED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BOOKING_STATUS", "Đơn đặt phòng đã hết hạn giữ chỗ, không thể hủy");
        }

        if (booking.getStatus() == BookingStatus.COMPLETED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BOOKING_STATUS", "Đơn đặt phòng đã hoàn tất kỳ nghỉ, không thể hủy");
        }

        if (booking.getStatus() != BookingStatus.PENDING_PAYMENT)
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_BOOKING_STATUS", "Chỉ hủy booking chưa thanh toán");
        booking.cancel(Instant.now());
        vouchers.releaseForBooking(booking.getId());
        Booking saved = bookingRepository.save(booking);
        return BookingResponse.from(saved);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public BookingResponse confirmBooking(String bookingCode) {
        Booking booking = bookingRepository.findByBookingCodeForUpdate(bookingCode)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND", "Không tìm thấy đơn đặt phòng"));

        if (booking.getStatus() == BookingStatus.CONFIRMED) {
            return BookingResponse.from(booking);
        }

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "BOOKING_CANCELLED", "Đơn đặt phòng đã bị hủy");
        }

        Instant now = Instant.now();
        if (booking.getStatus() == BookingStatus.EXPIRED || !booking.getHoldExpiresAt().isAfter(now)) {
            if (booking.getStatus() == BookingStatus.PENDING_PAYMENT) {
                booking.expire(now);
                bookingRepository.save(booking);
                vouchers.releaseForBooking(booking.getId());
            }
            throw new ApiException(HttpStatus.CONFLICT, "BOOKING_EXPIRED", "Thời hạn giữ phòng 15 phút đã hết hạn");
        }

        requirePaid(booking.getId());
        booking.confirm(now);
        Booking saved = bookingRepository.save(booking);
        return BookingResponse.from(saved);
    }

    @Transactional
    public BookingResponse completeBooking(String bookingCode, Long callerUserId, boolean isStaffOrAdmin) {
        if (!isStaffOrAdmin) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Chỉ nhân viên hoặc quản trị viên mới có thể hoàn tất đơn đặt phòng");
        }

        Booking booking = bookingRepository.findByBookingCodeForUpdate(bookingCode)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND", "Không tìm thấy đơn đặt phòng"));

        bookingRepository.requireHotelAccess(booking);
        if (booking.getStatus() == BookingStatus.COMPLETED) {
            return BookingResponse.from(booking);
        }

        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BOOKING_STATUS", "Chỉ đơn đặt phòng đã xác nhận (CONFIRMED) mới có thể hoàn tất");
        }

        requirePaid(booking.getId());
        if (booking.getEndAt().isAfter(Instant.now()))
            throw new ApiException(HttpStatus.CONFLICT, "STAY_NOT_FINISHED", "Chưa kết thúc kỳ nghỉ");
        if (bookingRepository.hasOpenStay(booking.getId()))
            throw new ApiException(HttpStatus.CONFLICT, "CHECKOUT_REQUIRED", "Cần xác nhận trả phòng trước khi hoàn tất kỳ nghỉ.");
        booking.complete(Instant.now());
        Booking saved = bookingRepository.save(booking);
        loyalty.awardCompletedBooking(saved.getId(), Instant.now());
        return BookingResponse.from(saved);
    }

    public int sweepExpiredHolds(Instant now) {
        List<Booking> expiredCandidates = bookingRepository.findByStatusAndHoldExpiresAtBefore(
                BookingStatus.PENDING_PAYMENT,
                now
        );

        int count = 0;
        for (Booking candidate : expiredCandidates) {
            if (expireHoldIfPending(candidate.getId(), now)) {
                count++;
            }
        }
        return count;
    }

    public boolean expireHoldIfPending(Long bookingId, Instant now) {
        return lifecycle.expire(bookingId, now);
    }

    public int autoCompleteDepartedBookings(Instant now) {
        List<Booking> departedCandidates = bookingRepository.findByStatusAndEndAtLessThanEqual(
                BookingStatus.CONFIRMED,
                now
        );

        int count = 0;
        for (Booking candidate : departedCandidates) {
            if (completeBookingIfConfirmed(candidate.getId(), now)) {
                count++;
            }
        }
        return count;
    }

    public boolean completeBookingIfConfirmed(Long bookingId, Instant now) {
        return lifecycle.complete(bookingId, now);
    }

    private void requirePaid(Long bookingId) {
        if (!payments.existsByBookingIdAndStatus(bookingId, com.hotelpms.payment.entity.PaymentStatus.SUCCEEDED))
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_REQUIRED", "Booking chưa có thanh toán thành công");
    }

    private String generateBookingCode() {
        String datePart = LocalDate.now(HOTEL_ZONE).format(DATE_CODE_FORMAT);
        String randomPart = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        return "BK" + datePart + "-" + randomPart;
    }
}
