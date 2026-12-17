package com.hotelpms.booking.stay;

import com.hotelpms.room.entity.Hotel;

import com.hotelpms.auth.security.StaffHotel;

import static com.hotelpms.booking.stay.StayLedger.conflict;

import com.hotelpms.room.service.RoomImageService;
import com.hotelpms.shared.api.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
class RoomServiceController {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final StayLedger ledger;
    private final RoomImageService images;
    RoomServiceController(JdbcTemplate jdbc, Clock clock, StayLedger ledger, RoomImageService images) {
        this.jdbc=jdbc;
        this.clock=clock;
        this.ledger=ledger;
        this.images=images;
    }

    record Menu(Long id, @NotNull @Pattern(regexp="FOOD|DRINK|LAUNDRY|TRANSFER") String category,
                @NotBlank @Size(max=100) String title, @Min(5000) @Max(100000000) long unitPrice, boolean active,
                Boolean removeImage) {}
    record MenuItem(long id, String category, String title, long unitPrice, boolean active, byte[] imageJpeg) {}
    record Order(@NotNull UUID key, @Positive long menuId, @Min(1) @Max(30) int quantity,
                 @NotNull @Size(max=300) String note, @Positive long unitPrice) {}
    record Extra(@NotNull UUID key, @NotNull @Pattern(regexp="MINIBAR|EXTRA") String category,
                 @NotBlank @Size(max=100) String title, @Min(1) @Max(100000000) long unitPrice,
                 @Min(1) @Max(30) int quantity, @NotNull @Size(max=300) String note) {}
    record DeskStay(String bookingCode, String roomNumber, String customer, int waiting, long balance) {}

    @GetMapping("/staff/operations")
    List<DeskStay> active(@RequestParam(required = false) Hotel hotelCode) {
        return jdbc.query("""
            SELECT b.booking_code,c.room_number_at_check_in,u.full_name,
                count(*) FILTER(WHERE o.status IN ('REQUESTED','PREPARING')) AS waiting,
                coalesce(sum(o.unit_price*o.quantity) FILTER(WHERE o.status='DELIVERED' AND o.payment_id IS NULL),0)
            FROM booking_check_ins c JOIN bookings b ON b.id=c.booking_id JOIN app_users u ON u.id=b.customer_id
            LEFT JOIN stay_orders o ON o.booking_id=b.id WHERE c.checked_out_at IS NULL
            AND b.room_type_id IN (SELECT id FROM room_types WHERE hotel_code=COALESCE(?,hotel_code))
            GROUP BY b.id,c.booking_id,u.id ORDER BY waiting DESC,c.room_number_at_check_in
            """, (r,i) -> new DeskStay(r.getString(1),r.getString(2),r.getString(3),r.getInt(4),r.getLong(5)), StaffHotel.forListing(hotelCode));
    }

    @GetMapping("/staff/operations/{code}/folio")
    StayLedger.Folio staffFolio(@PathVariable String code) { return ledger.read(code, null); }

    @GetMapping("/bookings/{code}/folio")
    StayLedger.Folio myFolio(@PathVariable String code, @AuthenticationPrincipal Jwt jwt) {
        return ledger.read(code, Long.parseLong(jwt.getSubject()));
    }

    @GetMapping("/bookings/{code}/folio/menu")
    List<MenuItem> menu(@PathVariable String code, @AuthenticationPrincipal Jwt jwt) {
        if (!ledger.read(code, Long.parseLong(jwt.getSubject())).open()) return List.of();
        return items(true);
    }

    @GetMapping("/admin/service-menu")
    List<MenuItem> all() { return items(false); }

    private List<MenuItem> items(boolean onlyActive) {
        return jdbc.query("SELECT id,category,title,unit_price,active,image_jpeg FROM service_menu WHERE active OR NOT ? ORDER BY id",
                (r,i) -> new MenuItem(r.getLong(1),r.getString(2),r.getString(3),r.getLong(4),r.getBoolean(5),r.getBytes(6)), onlyActive);
    }

    @PostMapping(value="/admin/service-menu", consumes=MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void save(@Valid @RequestBody Menu item) {
        save(item, null);
    }

    @PostMapping(value="/admin/service-menu", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveWithImage(@Valid @RequestPart("item") Menu item, @RequestPart("image") List<MultipartFile> files) {
        if (files.size()!=1 || Boolean.TRUE.equals(item.removeImage())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SERVICE_IMAGE", "Chỉ chọn một ảnh cho dịch vụ.");
        }
        save(item, images.validate(files, 0).getFirst().thumbnail());
    }

    private void save(Menu item, byte[] image) {
        if (item.id()==null) {
            jdbc.update("INSERT INTO service_menu(category,title,unit_price,active,image_jpeg) VALUES(?,?,?,?,?)",
                    item.category(),item.title().strip(),item.unitPrice(),item.active(),image);
        } else if (jdbc.update("""
                UPDATE service_menu SET category=?,title=?,unit_price=?,active=?,
                    image_jpeg=CASE WHEN ? THEN ? ELSE image_jpeg END WHERE id=?
                """, item.category(),item.title().strip(),item.unitPrice(),item.active(),
                image!=null || Boolean.TRUE.equals(item.removeImage()),image,item.id()) != 1) {
            throw conflict("Dịch vụ không còn tồn tại.");
        }
    }

    private long editable(String code, Long owner) {
        var stay = ledger.lockOpen(code,owner);
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM folio_payments WHERE booking_id=? AND status IN ('PENDING','REVIEW_REQUIRED') AND resolved_at IS NULL)
                """, Boolean.class, stay.getId()))) throw conflict("Đang chờ xác nhận thanh toán. Vui lòng tải lại sổ chi phí.");
        return stay.getId();
    }

    @Transactional
    @PostMapping("/bookings/{code}/folio/orders")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void order(@PathVariable String code, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Order input) {
        long actor = Long.parseLong(jwt.getSubject());
        long booking = editable(code,actor);
        var now = Timestamp.from(clock.instant());
        int added=jdbc.update("""
                INSERT INTO stay_orders(booking_id,request_key,menu_id,category,title,unit_price,quantity,note,
                      status,created_at,created_by,updated_at,updated_by)
                SELECT ?,?,id,category,title,unit_price,?,?,'REQUESTED',?,?,?,?
                FROM service_menu WHERE id=? AND active AND unit_price=?
                ON CONFLICT(booking_id,request_key) DO NOTHING
                """,booking,input.key(),input.quantity(),input.note().strip(),now,actor,now,actor,input.menuId(),input.unitPrice());
        if (added!=1) throw conflict("Yêu cầu trùng hoặc thực đơn đã thay đổi. Hãy tải lại.");
    }

    @Transactional
    @PostMapping("/staff/operations/{code}/charges")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void extra(@PathVariable String code, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Extra input) {
        long actor = Long.parseLong(jwt.getSubject());
        long booking = editable(code,null);
        var now = Timestamp.from(clock.instant());
        if (jdbc.update("""
                INSERT INTO stay_orders(booking_id,request_key,category,title,unit_price,quantity,note,
                      status,created_at,created_by,updated_at,updated_by)
                VALUES (?,?,?,?,?,?,?,'DELIVERED',?,?,?,?) ON CONFLICT(booking_id,request_key) DO NOTHING
                """,booking,input.key(),input.category(),input.title().strip(),input.unitPrice(),input.quantity(),
                input.note().strip(),now,actor,now,actor)!=1) throw conflict("Khoản thu đã được ghi nhận.");
    }

    @Transactional
    @PostMapping("/bookings/{code}/folio/orders/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable String code, @PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        long actor = Long.parseLong(jwt.getSubject());
        transition(editable(code,actor),id,actor,"CANCELLED","REQUESTED");
    }

    @Transactional
    @PostMapping("/staff/operations/{code}/orders/{id}/{action}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void process(@PathVariable String code, @PathVariable long id, @PathVariable String action,
                        @AuthenticationPrincipal Jwt jwt) {
        long actor = Long.parseLong(jwt.getSubject());
        long booking = editable(code,null);
        switch (action) {
            case "accept" -> transition(booking,id,actor,"PREPARING","REQUESTED");
            case "deliver" -> transition(booking,id,actor,"DELIVERED","PREPARING");
            case "cancel" -> transition(booking,id,actor,"CANCELLED","REQUESTED","PREPARING");
            case "void" -> {
                if (jdbc.update("""
                        UPDATE stay_orders SET status='CANCELLED',updated_at=?,updated_by=?
                        WHERE booking_id=? AND id=? AND menu_id IS NULL AND payment_id IS NULL AND status='DELIVERED'
                        """,Timestamp.from(clock.instant()),actor,booking,id)!=1)
                    throw conflict("Chỉ hủy được khoản nhập tại quầy khi chưa thu tiền.");
            }
            default -> throw conflict("Thao tác không hợp lệ.");
        }
    }

    private void transition(long booking, long id, long actor, String next, String... from) {
        if (jdbc.update("""
                UPDATE stay_orders SET updated_by=?,updated_at=?,status=?
                WHERE id=? AND booking_id=? AND status IN (?,?) AND payment_id IS NULL
                """,actor,Timestamp.from(clock.instant()),next,id,booking,from[0],from[from.length-1])!=1)
            throw conflict("Dịch vụ đã được xử lý hoặc không thuộc phòng này.");
    }
}
