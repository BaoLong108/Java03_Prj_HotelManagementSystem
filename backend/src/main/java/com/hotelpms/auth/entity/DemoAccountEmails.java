package com.hotelpms.auth.entity;

import java.util.Set;

public final class DemoAccountEmails {
    public static final String CUSTOMER = "customer@hotel-pms.test";
    public static final String STAFF = "staff@hotel-pms.test";
    public static final String ADMIN = "admin@hotel-pms.test";
    public static final Set<String> DEVELOPMENT = Set.of(CUSTOMER, STAFF, ADMIN);
    public static final Set<String> RESERVED = Set.of(CUSTOMER, STAFF, ADMIN, "staff@hotel.dev", "admin@hotel.dev");

    private DemoAccountEmails() {}
}
