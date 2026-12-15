package com.hotelpms.booking.checkin;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/staff/quick-check-in")
class QuickCheckInController {
    private final QuickCheckInService service;

    QuickCheckInController(QuickCheckInService service) { this.service = service; }

    @PostMapping("/lookup")
    QuickCheckInService.Detail lookup(@Valid @RequestBody QuickCheckInService.Input input) {
        return service.lookup(input);
    }

    @PostMapping("/confirm")
    QuickCheckInService.Detail confirm(@Valid @RequestBody QuickCheckInService.Input input, @AuthenticationPrincipal Jwt jwt) {
        return service.confirm(input, Long.parseLong(jwt.getSubject()));
    }
}
