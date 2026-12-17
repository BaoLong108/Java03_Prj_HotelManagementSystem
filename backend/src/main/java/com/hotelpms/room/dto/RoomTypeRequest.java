package com.hotelpms.room.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import com.hotelpms.room.entity.Hotel;
import java.math.BigDecimal;

/**
 * Request body dùng cho tạo mới và cập nhật loại phòng.
 */
public record RoomTypeRequest(

        @NotBlank(message = "Mã loại phòng không được trống")
        @Size(max = 30, message = "Mã loại phòng tối đa 30 ký tự")
        String code,

        @NotBlank(message = "Tên loại phòng không được trống")
        @Size(max = 120, message = "Tên loại phòng tối đa 120 ký tự")
        String name,

        String description,

        @NotNull(message = "Sức chứa tối đa không được null")
        @Positive(message = "Sức chứa tối đa phải lớn hơn 0")
        Short maxOccupancy,

        @NotNull(message = "Giá mỗi đêm không được null")
        @DecimalMin(value = "0.0", message = "Giá mỗi đêm không được âm")
        @jakarta.validation.constraints.Digits(integer = 13, fraction = 2)
        BigDecimal basePricePerNight,
        @Size(max = 20) java.util.List<@NotBlank @Size(max = 80) String> amenities,
        Hotel hotelCode
) {
    public RoomTypeRequest(String code, String name, String description, Short maxOccupancy, BigDecimal price) {
        this(code, name, description, maxOccupancy, price, null, null);
    }
}
