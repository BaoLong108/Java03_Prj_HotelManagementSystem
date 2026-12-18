package com.hotelpms.auth.controller;

import com.hotelpms.auth.entity.RoleCode;
import com.hotelpms.auth.service.StaffAccounts;
import com.hotelpms.auth.validation.ValidPassword;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/staff")
class AdminStaffController {
    private final StaffAccounts staff;

    AdminStaffController(StaffAccounts staff) { this.staff = staff; }

    record Create(@NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(max = 150) String fullName,
            @ValidPassword @Size(min = 12) String password, com.hotelpms.room.entity.Hotel hotelCode, RoleCode role) {}
    record Update(@NotNull Boolean active) {}

    @GetMapping
    StaffAccounts.Results<StaffAccounts.Account> list(@RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page) {
        return staff.list(page);
    }

    @GetMapping("/audit")
    StaffAccounts.Results<StaffAccounts.Event> audit(@RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page) {
        return staff.audit(page);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    StaffAccounts.Account create(@Valid @RequestBody Create input, @AuthenticationPrincipal Jwt jwt) {
        return staff.create(input.email(), input.fullName(), input.password(), input.hotelCode(), input.role(), Long.parseLong(jwt.getSubject()));
    }

    @PatchMapping("/{id}/active")
    StaffAccounts.Account update(@PathVariable long id, @Valid @RequestBody Update input,
            @AuthenticationPrincipal Jwt jwt) {
        return staff.setActive(id, input.active(), Long.parseLong(jwt.getSubject()));
    }
}
