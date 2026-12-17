package com.hotelpms.booking.stay;

import com.hotelpms.booking.repository.BookingRepository;
import com.hotelpms.room.service.RoomImageService;
import com.hotelpms.shared.api.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
class StayReviewController {
    private final JdbcTemplate jdbc;
    private final BookingRepository bookings;
    private final RoomImageService images;
    private final Clock clock;

    StayReviewController(JdbcTemplate jdbc, BookingRepository bookings, RoomImageService images, Clock clock) {
        this.jdbc=jdbc;
        this.bookings=bookings;
        this.images=images;
        this.clock=clock;
    }

    // No guest name, customer ID, booking identifier or room number leaves this projection.
    record Review(long id, String roomType, int rating, String body, Instant submittedAt, int photos,
                  String reply, boolean hidden) {}
    record Page(List<Review> items, long count, double average) {}
    record Reply(@NotBlank @Size(max=1000) String text) {}
    record Visibility(@NotNull Boolean hidden) {}

    private static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND,"REVIEW_NOT_FOUND","Không tìm thấy đánh giá hoặc kỳ nghỉ.");
    }

    @PostMapping(value="/bookings/{code}/review", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void submit(@PathVariable String code, @AuthenticationPrincipal Jwt jwt,
                       @RequestParam int rating, @RequestParam String body,
                       @RequestParam(required=false) List<MultipartFile> photos) {
        var booking=bookings.findByBookingCodeForUpdate(code).orElseThrow(StayReviewController::missing);
        if (booking.getCustomerId()!=Long.parseLong(jwt.getSubject())) throw missing();
        if (rating<1 || rating>5 || body.isBlank() || body.length()>1000 || (photos!=null && photos.size()>3))
            throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_REVIEW","Chọn 1–5 sao, nhập nhận xét tối đa 1.000 ký tự và tối đa 3 ảnh.");
        var ids=jdbc.queryForList("""
                INSERT INTO stay_reviews(booking_id,room_type_id,rating,body,submitted_at)
                SELECT booking_id,?,?,?,? FROM booking_check_ins WHERE booking_id=? AND checked_out_at IS NOT NULL
                ON CONFLICT(booking_id) DO NOTHING RETURNING id
                """,Long.class,booking.getRoomTypeId(),rating,body.strip(),Timestamp.from(clock.instant()),booking.getId());
        if (ids.isEmpty()) throw StayLedger.conflict("Mỗi kỳ nghỉ chỉ được đánh giá một lần sau khi trả phòng.");
        if (photos!=null && !photos.isEmpty()) {
            var checked=images.validate(photos,0);
            for (int i=0;i<checked.size();i++) {
                var image=checked.get(i);
                jdbc.update("INSERT INTO review_photos(review_id,position,content_type,image_data) VALUES (?,?,?,?)",
                        ids.getFirst(),i,image.contentType(),image.data());
            }
        }
    }

    @GetMapping("/rooms/{id}/reviews")
    Page room(@PathVariable long id, @RequestParam(defaultValue="0") int page) {
        return list("r.room_type_id=? AND NOT r.hidden AND t.is_active",id,page);
    }

    @GetMapping("/bookings/{code}/review")
    List<Review> mine(@PathVariable String code, @AuthenticationPrincipal Jwt jwt) {
        var booking=bookings.findByBookingCodeAndCustomerId(code,Long.parseLong(jwt.getSubject()))
                .orElseThrow(StayReviewController::missing);
        return list("r.booking_id=?",booking.getId(),0).items();
    }

    @GetMapping("/admin/reviews")
    Page admin(@RequestParam(defaultValue="0") int page) {
        return list("r.id>?",0,page);
    }

    private Page list(String filter,long id,int page) {
        if (page<0) throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_PAGE","Trang không hợp lệ.");
        String from=" FROM stay_reviews r JOIN room_types t ON t.id=r.room_type_id WHERE "+filter;
        var items=jdbc.query("""
                SELECT r.id,t.name,r.rating,r.body,r.submitted_at,
                       (SELECT count(*) FROM review_photos WHERE review_id=r.id),r.reply,r.hidden
                """+from+" ORDER BY r.id DESC LIMIT 6 OFFSET ?",(r,i)->new Review(r.getLong(1),r.getString(2),
                r.getInt(3),r.getString(4),r.getTimestamp(5).toInstant(),r.getInt(6),r.getString(7),r.getBoolean(8)),id,page*6L);
        return jdbc.queryForObject("SELECT count(*),round(avg(r.rating),1)"+from,
                (r,i)->new Page(items,r.getLong(1),r.getDouble(2)),id);
    }

    @GetMapping("/reviews/{id}/photos/{index}")
    ResponseEntity<byte[]> photo(@PathVariable long id, @PathVariable int index) {
        return jdbc.query("""
                SELECT p.content_type,p.image_data FROM review_photos p JOIN stay_reviews r ON p.review_id=r.id
                JOIN room_types t ON t.id=r.room_type_id WHERE r.id=? AND p.position=? AND NOT r.hidden AND t.is_active
                """,(r,i)->ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(r.getString(1))).body(r.getBytes(2)),id,index)
                .stream().findFirst().orElseThrow(StayReviewController::missing);
    }

    @PostMapping("/admin/reviews/{id}/reply")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reply(@PathVariable long id,@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Reply body) {
        if (jdbc.update("UPDATE stay_reviews SET reply=?, replied_by=?, replied_at=? WHERE id=?",
                body.text().strip(),Long.parseLong(jwt.getSubject()),Timestamp.from(clock.instant()),id)!=1) throw missing();
    }

    @PostMapping("/admin/reviews/{id}/visibility")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void visibility(@PathVariable long id,@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Visibility body) {
        if (jdbc.update("UPDATE stay_reviews SET hidden=?, moderated_by=?, moderated_at=? WHERE id=?",
                body.hidden(),Long.parseLong(jwt.getSubject()),Timestamp.from(clock.instant()),id)!=1) throw missing();
    }
}
