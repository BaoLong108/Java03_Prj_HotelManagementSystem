package com.hotelpms.booking.controller;

import com.hotelpms.room.entity.Hotel;
import com.hotelpms.booking.dto.FloorOverview;
import com.hotelpms.booking.service.StaffReadService;
import java.time.Instant;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/staff")
public class StaffReadController {
 private final StaffReadService reads;
 public StaffReadController(StaffReadService reads){this.reads=reads;}
 @GetMapping("/floor-overview")
 @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
 public FloorOverview floorOverview(@RequestParam(required = false) Hotel hotelCode) { return reads.floorOverview(Instant.now(), hotelCode); }
 @GetMapping("/room-calendar")
 public Map<String,Object> calendar(@RequestParam Instant from,@RequestParam Instant to,
   @RequestParam(required=false) Long roomTypeId, @RequestParam(required = false) Hotel hotelCode){return reads.calendar(from,to,roomTypeId,hotelCode);}
 @GetMapping("/bookings/search")
 public Map<String,Object> search(@RequestParam(required=false) String bookingCode,@RequestParam(required=false) String phone){
  return reads.search(bookingCode,phone);
 }
}
