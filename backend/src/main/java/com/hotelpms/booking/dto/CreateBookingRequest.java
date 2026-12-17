package com.hotelpms.booking.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record CreateBookingRequest(
        @NotNull(message = "roomTypeId không được để trống")
        Long roomTypeId,

        @Positive(message = "guestCount phải lớn hơn 0")
        short guestCount,

        @NotNull(message = "startAt không được để trống")
        Instant startAt,

        @NotNull(message = "endAt không được để trống")
        Instant endAt,

        @Pattern(regexp = "[a-f0-9]{64}", message = "Phiên bản báo giá không hợp lệ")
        String quoteVersion,
        BuffetSelection buffet
) {
    public record BuffetSelection(int guests, List<LocalDate> dates) {}

    public CreateBookingRequest(Long roomTypeId, short guestCount, Instant startAt, Instant endAt, String quoteVersion) {
        this(roomTypeId, guestCount, startAt, endAt, quoteVersion, null);
    }

    public CreateBookingRequest(Long roomTypeId, short guestCount, Instant startAt, Instant endAt) {
        this(roomTypeId, guestCount, startAt, endAt, null);
    }
}
