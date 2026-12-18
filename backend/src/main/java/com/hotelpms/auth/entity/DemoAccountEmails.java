package com.hotelpms.auth.entity;

import com.hotelpms.room.entity.Hotel;
import java.util.Set;

public final class DemoAccountEmails {
    public static final String CUSTOMER = "customer@hotel-pms.test";
    public static final String STAFF = "staff@hotel-pms.test";
    public static final String CSKH = "cskh@hotel-pms.test";
    public static final String ADMIN = "admin@hotel-pms.test";
    public static String staff(Hotel hotel) {
        return hotel == Hotel.SH ? STAFF : "staff." + hotel.name().toLowerCase(java.util.Locale.ROOT) + "@hotel-pms.test";
    }
    public static final Set<String> DEVELOPMENT = java.util.stream.Stream.concat(
            java.util.stream.Stream.of(CUSTOMER, ADMIN, CSKH), java.util.Arrays.stream(Hotel.values()).map(DemoAccountEmails::staff))
            .collect(java.util.stream.Collectors.toUnmodifiableSet());
    public static final Set<String> RESERVED = java.util.stream.Stream.concat(DEVELOPMENT.stream(),
            java.util.stream.Stream.of("staff@hotel.dev", "admin@hotel.dev"))
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    private DemoAccountEmails() {}
}
