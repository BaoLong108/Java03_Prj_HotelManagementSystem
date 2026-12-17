package com.hotelpms.auth.security;

import com.hotelpms.room.entity.Hotel;
import com.hotelpms.shared.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;

/** The staff assignment always comes from the authenticated user. */
public final class StaffHotel {
    private StaffHotel() {}

    public static String current() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"))
                || auth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_STAFF"))) return null;
        if (auth.getDetails() instanceof Hotel hotel) return hotel.name();
        throw denied();
    }

    /** A list filter may narrow an admin view, never expand staff access. */
    public static String forListing(Hotel filter) {
        String assigned = current();
        if (filter == null) return assigned;
        if (assigned != null && !assigned.equals(filter.name())) throw denied();
        return filter.name();
    }

    public static ApiException denied() {
        return new ApiException(HttpStatus.FORBIDDEN, "STAFF_HOTEL_MISMATCH",
                "Bạn chỉ được thao tác tại khách sạn được phân công.");
    }
}
