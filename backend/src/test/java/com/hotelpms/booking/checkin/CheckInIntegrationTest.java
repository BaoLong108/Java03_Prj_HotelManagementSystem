package com.hotelpms.booking.checkin;

import static com.hotelpms.booking.service.BookingService.HOTEL_ZONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.hotelpms.auth.repository.UserRepository;
import com.hotelpms.auth.service.JwtService;
import com.hotelpms.booking.service.BookingLifecycleTransitions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestContext;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.AbstractTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {"app.booking.scheduler.enabled=false", "app.loyalty.scheduler.enabled=false",
        "app.vnpay.enabled=true","app.vnpay.tmn-code=QATEST01","app.vnpay.hash-secret=stay-unit-test-only-not-a-real-credential",
        "app.vnpay.ipn-url=https://payment-fixture.example.test/api/v1/payments/vnpay/ipn"})
@ActiveProfiles("test")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners(listeners = CheckInIntegrationTest.PostgresCleanup.class,
        mergeMode = TestExecutionListeners.MergeMode.MERGE_WITH_DEFAULTS)
class CheckInIntegrationTest {
    private static final long CUSTOMER = 88001, OTHER = 88002, STAFF = 88003, ADMIN = 88004, BOOKING_ID = 88001;
    private static final String BOOKING = "/api/v1/bookings/QA-ARRIVAL";
    private static final String QUEUE = "/api/v1/staff/check-in-requests";
    private static EmbeddedPostgres postgres;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired UserRepository users;
    @Autowired ObjectMapper json;
    @Autowired BookingLifecycleTransitions lifecycle;
    @org.springframework.test.context.bean.override.mockito.MockitoBean java.time.Clock clock;

    private LocalDate stay;
    private OffsetDateTime checkout;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws IOException {
        String external = System.getenv("TEST_DB_URL");
        if (external == null || external.isBlank()) {
            postgres = EmbeddedPostgres.builder().setPort(0).start();
            registry.add("spring.datasource.url", () -> postgres.getJdbcUrl("postgres", "postgres"));
            registry.add("spring.datasource.username", () -> "postgres");
            registry.add("spring.datasource.password", () -> "postgres");
        } else {
            registry.add("spring.datasource.url", () -> external);
            registry.add("spring.datasource.username", () -> System.getenv("TEST_DB_USER"));
            registry.add("spring.datasource.password", () -> System.getenv("TEST_DB_PASSWORD"));
        }
        registry.add("app.jwt.secret", () -> "check-in-integration-signing-key-at-least-32-characters");
    }

    public static class PostgresCleanup extends AbstractTestExecutionListener {
        @Override public int getOrder() { return 1000; }
        @Override public void afterTestClass(TestContext context) throws IOException { if (postgres != null) postgres.close(); }
    }

    @BeforeEach
    void setup() {
        org.mockito.Mockito.when(clock.instant()).thenAnswer(invocation -> Instant.now());
        stay = LocalDate.now(HOTEL_ZONE).plusDays(1);
        checkout = stay.plusDays(2).atTime(10, 0).atZone(HOTEL_ZONE).toOffsetDateTime();
        user(CUSTOMER, "CUSTOMER");
        user(OTHER, "CUSTOMER");
        user(STAFF, "STAFF");
        user(ADMIN, "ADMIN");
        jdbc.update("INSERT INTO customer_profiles(user_id,tier_code) VALUES (?,'VIP')", CUSTOMER);
        jdbc.update("INSERT INTO room_types(id,code,name,max_occupancy,base_price_per_night) VALUES (88001,'QA_ARRIVAL','Arrival QA',2,9900000)");
        jdbc.update("INSERT INTO physical_rooms(id,room_type_id,room_number) VALUES (88001,88001,'QA-ARRIVAL')");
        jdbc.update("""
                INSERT INTO bookings(id,booking_code,customer_id,room_type_id,physical_room_id,guest_count,
                    start_at,end_at,hold_expires_at,base_amount,discount_amount,payable_amount)
                VALUES (?,'QA-ARRIVAL',?,88001,88001,2,?,?,now() + interval '15 minutes',2500000,250000,2250000)
                """, BOOKING_ID, CUSTOMER, stay.atTime(12, 0).atZone(HOTEL_ZONE).toOffsetDateTime(), checkout);
    }

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM room_blocks WHERE physical_room_id=88001");
        jdbc.update("DELETE FROM booking_check_ins WHERE booking_id=88010");
        jdbc.update("DELETE FROM payment_attempts WHERE booking_id=88010");
        jdbc.update("DELETE FROM bookings WHERE id=88010");
        jdbc.update("DELETE FROM booking_check_ins WHERE booking_id=?", BOOKING_ID);
        jdbc.update("DELETE FROM service_menu WHERE title='QA-Arrival-Tea'");
        jdbc.update("DELETE FROM check_in_requests WHERE booking_id=?", BOOKING_ID);
        jdbc.update("DELETE FROM loyalty_awards WHERE booking_id=?", BOOKING_ID);
        jdbc.update("DELETE FROM payment_attempts WHERE booking_id=?", BOOKING_ID);
        jdbc.update("DELETE FROM bookings WHERE id=?", BOOKING_ID);
        jdbc.update("DELETE FROM physical_rooms WHERE id=88001");
        jdbc.update("DELETE FROM room_types WHERE id=88001");
        jdbc.update("DELETE FROM customer_profiles WHERE user_id=?", CUSTOMER);
        jdbc.update("DELETE FROM user_roles WHERE user_id IN (?,?,?,?)", CUSTOMER, OTHER, STAFF, ADMIN);
        jdbc.update("DELETE FROM app_users WHERE id IN (?,?,?,?)", CUSTOMER, OTHER, STAFF, ADMIN);
    }

    @Test
    void timelineProjectsPendingAndPaidSnapshotsAndOnlyOwnerCanView() throws Exception {
        mvc.perform(get(BOOKING + "/timeline")).andExpect(status().isUnauthorized());
        mvc.perform(get(BOOKING + "/timeline").header("Authorization", auth(OTHER))).andExpect(status().isNotFound());
        mvc.perform(get(BOOKING + "/timeline").header("Authorization", auth(STAFF))).andExpect(status().isForbidden());
        mvc.perform(get(BOOKING + "/timeline").header("Authorization", auth(CUSTOMER)))
                .andExpect(jsonPath("$.milestones[0].stage").value("CREATED"))
                .andExpect(jsonPath("$.milestones[1].stage").value("PAYMENT_PENDING"))
                .andExpect(jsonPath("$.payment").isEmpty()).andExpect(jsonPath("$.confirmationPdfAvailable").value(false));
        pay();
        mvc.perform(get(BOOKING + "/timeline").header("Authorization", auth(CUSTOMER)))
                .andExpect(jsonPath("$.booking.baseAmount").value(2500000))
                .andExpect(jsonPath("$.booking.discountAmount").value(250000))
                .andExpect(jsonPath("$.booking.payableAmount").value(2250000))
                .andExpect(jsonPath("$.room.name").value("Arrival QA"))
                .andExpect(jsonPath("$.nights").value(2))
                .andExpect(jsonPath("$.payment.amount").value(2250000))
                .andExpect(jsonPath("$.milestones[1].stage").value("PAYMENT_SUCCEEDED"))
                .andExpect(jsonPath("$.milestones[2].stage").value("CONFIRMED"))
                .andExpect(jsonPath("$.milestones.length()").value(3))
                .andExpect(jsonPath("$.confirmationPdfAvailable").value(true));
    }

    @Test
    void approvalPersistsAuditWithoutChangingBookingOrPhysicalAssignment() throws Exception {
        pay();
        long id = create();
        mvc.perform(get(QUEUE).param("status", "PENDING").param("code", "qa-arr").header("Authorization", auth(STAFF)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].request.id").value(id))
                .andExpect(jsonPath("$.items[0].customerId").doesNotExist());
        assertThat(code(review(id, CUSTOMER, "APPROVED", ""))).isEqualTo(403);
        assertThat(code(review(id, STAFF, "APPROVED", ""))).isEqualTo(200);
        assertThat(code(review(id, ADMIN, "REJECTED", "Late"))).isEqualTo(409);
        assertThat(code(submit(CUSTOMER, stay.atTime(13, 0).toString()))).isEqualTo(409);
        mvc.perform(get(BOOKING + "/timeline").header("Authorization", auth(CUSTOMER)))
                .andExpect(jsonPath("$.booking.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.requests[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.requests[0].reviewedBy").doesNotExist())
                .andExpect(jsonPath("$.milestones[4].stage").value("CHECK_IN_APPROVED"))
                .andExpect(jsonPath("$.milestones.length()").value(5));
        assertThat(jdbc.queryForObject("SELECT physical_room_id FROM bookings WHERE id=?", Long.class, BOOKING_ID)).isEqualTo(88001);
        assertThat(jdbc.queryForObject("SELECT reviewed_by FROM check_in_requests WHERE id=?", Long.class, id)).isEqualTo(STAFF);
    }

    @Test
    void rejectsInvalidSubmissionsAndUsesServerWindow() throws Exception {
        var arrival = stay.atTime(13, 0).toString();
        assertThat(code(post(BOOKING + "/check-in-requests"))).isEqualTo(401);
        assertThat(code(submit(OTHER, arrival))).isEqualTo(404);
        assertThat(code(submit(CUSTOMER, arrival))).isEqualTo(409);
        pay();
        assertThat(code(submit(CUSTOMER, stay.atTime(11, 0).toString()))).isEqualTo(400);
        assertThat(code(submit(CUSTOMER, checkout.toLocalDateTime().toString()))).isEqualTo(400);
        jdbc.update("UPDATE bookings SET start_at=start_at+interval '7 days',end_at=end_at+interval '7 days' WHERE id=?", BOOKING_ID);
        assertThat(code(submit(CUSTOMER, stay.plusDays(7).atTime(13, 0).toString()))).isEqualTo(409);
    }

    @Test
    void showsCancelledAndExpiredBookingsWithoutOfferingCheckIn() throws Exception {
        mvc.perform(post(BOOKING + "/cancel").header("Authorization", auth(CUSTOMER))).andExpect(status().isOk());
        assertTerminal("CANCELLED");
        assertThat(code(submit(CUSTOMER, stay.atTime(13, 0).toString()))).isEqualTo(409);
        jdbc.update("UPDATE bookings SET status='PENDING_PAYMENT',cancelled_at=NULL,hold_expires_at=now()-interval '1 second' WHERE id=?", BOOKING_ID);
        assertThat(lifecycle.expire(BOOKING_ID, Instant.now())).isTrue();
        assertTerminal("EXPIRED");
        assertThat(code(submit(CUSTOMER, stay.atTime(13, 0).toString()))).isEqualTo(409);
    }

    @Test
    void rejectionRequiresReasonAndAllowsAnotherRequestWhichOwnerCanWithdraw() throws Exception {
        pay();
        long first = create();
        assertThat(code(review(first, ADMIN, "REJECTED", "   "))).isEqualTo(400);
        mvc.perform(review(first, ADMIN, "REJECTED", "  Không thể đến sớm  ")).andExpect(status().isOk())
                .andExpect(jsonPath("$.request.rejectionReason").value("Không thể đến sớm"));
        long second = create();
        assertThat(code(cancel(second, OTHER))).isEqualTo(404);
        assertThat(code(cancel(second, CUSTOMER))).isEqualTo(200);
        assertThat(code(review(second, ADMIN, "APPROVED", ""))).isEqualTo(409);
        mvc.perform(get(QUEUE).param("status", "CANCELLED").header("Authorization", auth(ADMIN)))
                .andExpect(jsonPath("$.items[0].request.id").value(second));
    }

    @Test
    void locksDuplicateSubmissionsAndCompetingStaffDecisions() throws Exception {
        pay();
        var arrival = stay.atTime(13, 0).toString();
        assertRace(submit(CUSTOMER, arrival), submit(CUSTOMER, arrival), 201, 409);
        long id = jdbc.queryForObject("SELECT id FROM check_in_requests WHERE booking_id=?", Long.class, BOOKING_ID);
        assertRace(review(id, STAFF, "APPROVED", ""), review(id, ADMIN, "REJECTED", "Không thể duyệt"), 200, 409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM check_in_requests WHERE booking_id=?", Integer.class, BOOKING_ID)).isEqualTo(1);
    }

    @Test
    void serializesOwnerWithdrawalAndStaffApproval() throws Exception {
        pay();
        long id = create();
        assertRace(cancel(id, CUSTOMER), review(id, STAFF, "APPROVED", ""), 200, 409);
        assertThat(jdbc.queryForObject("SELECT status FROM check_in_requests WHERE id=?", String.class, id)).isIn("APPROVED", "CANCELLED");
    }

    @Test
    void pendingRequestsInvalidateAtCheckoutAndCompletionDoesNotDependOnThem() throws Exception {
        pay();
        long id = create();
        assertThat(lifecycle.complete(BOOKING_ID, checkout.toInstant().minusMillis(1))).isFalse();
        assertThat(lifecycle.complete(BOOKING_ID, checkout.toInstant())).isTrue();
        assertThat(lifecycle.complete(BOOKING_ID, checkout.toInstant().plusSeconds(1))).isFalse();
        mvc.perform(get(BOOKING + "/timeline").header("Authorization", auth(CUSTOMER)))
                .andExpect(jsonPath("$.booking.status").value("COMPLETED"))
                .andExpect(jsonPath("$.requests[0].status").value("INVALIDATED"))
                .andExpect(jsonPath("$.milestones[4].stage").value("COMPLETED"));
        assertThat(code(review(id, STAFF, "APPROVED", ""))).isEqualTo(409);
        assertThat(code(submit(CUSTOMER, stay.atTime(13, 0).toString()))).isEqualTo(409);
    }

    @Test
    void cancellationInvalidatesPendingRequestWithoutRewritingHistory() throws Exception {
        pay();
        long id = create();
        // Existing customer cancellation applies to unpaid holds only. Cover an externally cancelled booking defensively.
        jdbc.update("UPDATE bookings SET status='CANCELLED', cancelled_at=now() WHERE id=?", BOOKING_ID);
        assertThat(code(review(id, STAFF, "APPROVED", ""))).isEqualTo(409);
        mvc.perform(get(QUEUE).param("status", "INVALIDATED").header("Authorization", auth(STAFF)))
                .andExpect(jsonPath("$.items[0].request.id").value(id));
        assertThat(jdbc.queryForObject("SELECT status FROM check_in_requests WHERE id=?", String.class, id)).isEqualTo("PENDING");
    }

    private static final String QUICK = "/api/v1/staff/quick-check-in/";
    private static final Map<String, String> MANUAL = Map.of("bookingCode", "qa-arrival");

    @Test
    void qrIsOwnerOnlyAndRequiresAnAuthenticatedStaffMemberAndAnIntactSignature() throws Exception {
        pay();
        String token = pass("TOO_EARLY");
        assertThat(token).startsWith("SH1.").doesNotContain("QA-ARRIVAL", "Arrival fixture", "@");
        var qr = Map.of("qrToken", token);
        var tampered = Map.of("qrToken", token.substring(0, token.length() - 1) + (token.endsWith("A") ? "B" : "A"));
        for (var operation : new String[]{"lookup", "confirm"}) {
            mvc.perform(post(QUICK + operation).contentType("application/json").content(json.writeValueAsString(qr)))
                    .andExpect(status().isUnauthorized());
            assertThat(code(quick(operation, CUSTOMER, qr))).isEqualTo(403);
            assertThat(code(quick(operation, STAFF, tampered))).isEqualTo(400);
            assertThat(code(quick(operation, STAFF, Map.of("qrToken", "QA-ARRIVAL")))).isEqualTo(400);
            assertThat(code(quick(operation, ADMIN, Map.of("qrToken", token, "bookingCode", "QA-ARRIVAL")))).isEqualTo(400);
        }
        mvc.perform(quick("lookup", STAFF, qr)).andExpect(status().isOk())
                .andExpect(jsonPath("$.customerName").value("Arrival fixture"))
                .andExpect(jsonPath("$.roomTypeName").value("Arrival QA"))
                .andExpect(jsonPath("$.roomNumber").value("QA-ARRIVAL"))
                .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.state").value("TOO_EARLY"))
                .andExpect(jsonPath("$.qrToken").doesNotExist()).andExpect(jsonPath("$.email").doesNotExist());
        assertThat(code(quick("confirm", STAFF, qr))).isEqualTo(409);
    }

    @Test
    void deskVisitIsAuditedAndClosesPendingNoticesWithoutCompletingTheBooking() throws Exception {
        pay();
        long request = create();
        openStay();
        var qr = Map.of("qrToken", pass("READY"));
        mvc.perform(quick("confirm", STAFF, qr)).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CHECKED_IN")).andExpect(jsonPath("$.checkedInAt").isNotEmpty())
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM booking_check_ins WHERE booking_id=? AND physical_room_id=88001 AND source='QR'
                    AND checked_in_by=? AND checked_in_at IS NOT NULL
                """, Integer.class, BOOKING_ID, STAFF)).isOne();
        assertThat(code(review(request, ADMIN, "APPROVED", ""))).isEqualTo(409);
        assertThat(code(submit(CUSTOMER, stay.atTime(13, 0).toString()))).isEqualTo(409);
        mvc.perform(get(BOOKING + "/timeline").header("Authorization", auth(CUSTOMER)))
                .andExpect(jsonPath("$.requests[0].status").value("INVALIDATED"))
                .andExpect(jsonPath("$.checkIn.state").value("CHECKED_IN"))
                .andExpect(jsonPath("$.checkIn.qrToken").isEmpty()).andExpect(jsonPath("$.eligibility.allowed").value(false))
                .andExpect(jsonPath("$.milestones[?(@.stage == 'CHECKED_IN')]").isNotEmpty());
        assertThat(code(quick("confirm", ADMIN, qr))).isEqualTo(409);
        assertThat(code(quick("confirm", STAFF, MANUAL))).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loyalty_awards WHERE booking_id=?", Integer.class, BOOKING_ID)).isZero();
        assertThat(lifecycle.complete(BOOKING_ID, checkout.toInstant())).isFalse();
        assertThat(code(depart(STAFF, ""))).isEqualTo(200);
        assertThat(lifecycle.complete(BOOKING_ID, checkout.toInstant())).isFalse();
    }

    private static final String STAYS = "/api/v1/staff/stays";
    private static final String OVERDUE = STAYS + "/overdue";
    private static final String ALERT_ROOM = "$[?(@.roomNumber == 'QA-ARRIVAL')]";

    private RequestBuilder explain(long actor, String reason) throws Exception {
        return post(STAYS + "/delay-report").header("Authorization", auth(actor)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("bookingCode", "QA-ARRIVAL", "reason", reason)));
    }

    private void checkAlert(long actor, boolean visible) throws Exception {
        mvc.perform(get(OVERDUE).header("Authorization", auth(actor))).andExpect(status().isOk())
                .andExpect(visible ? jsonPath(ALERT_ROOM).isNotEmpty() : jsonPath(ALERT_ROOM).isEmpty());
    }

    @Test
    void delayReportRequiresAnOpenStayOverOneHourAndDoesNotCheckOut() throws Exception {
        pay();
        var cutoff = checkout.plusHours(1).toInstant();
        org.mockito.Mockito.when(clock.instant()).thenReturn(cutoff.plusSeconds(1));
        checkAlert(STAFF, false);
        assertThat(code(explain(STAFF, "Chưa trả phòng"))).isEqualTo(409);
        org.mockito.Mockito.when(clock.instant()).thenReturn(checkout.minusHours(1).toInstant());
        assertThat(code(quick("confirm", STAFF, MANUAL))).isEqualTo(200);
        org.mockito.Mockito.when(clock.instant()).thenReturn(cutoff);
        checkAlert(STAFF, false);
        assertThat(code(explain(ADMIN, "Chưa đến hạn"))).isEqualTo(409);
        org.mockito.Mockito.when(clock.instant()).thenReturn(cutoff.plusSeconds(1));
        checkAlert(STAFF, true);
        mvc.perform(get(OVERDUE).param("hotelCode","MK").header("Authorization", auth(ADMIN)))
                .andExpect(status().isOk()).andExpect(jsonPath(ALERT_ROOM).isEmpty());
        assertThat(code(explain(STAFF, "  "))).isEqualTo(400);
        assertThat(code(explain(CUSTOMER, "Khách yêu cầu"))).isEqualTo(403);
        assertThat(code(explain(STAFF, " Khách chờ xe "))).isEqualTo(204);
        assertThat(code(explain(ADMIN, "Khác"))).isEqualTo(409);
        checkAlert(ADMIN, false);
        mvc.perform(get(STAYS).header("Authorization", auth(ADMIN))).andExpect(status().isOk())
                .andExpect(jsonPath(DESK_ROOM + ".delayReport.reason").value("Khách chờ xe"))
                .andExpect(jsonPath(DESK_ROOM + ".delayReport.reportedBy").value("Arrival fixture"))
                .andExpect(jsonPath(DESK_ROOM + ".delayReport.reportedAt").isNotEmpty());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM booking_check_ins WHERE booking_id=? AND checked_out_at IS NULL AND delay_reported_by=?", Integer.class, BOOKING_ID, STAFF)).isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loyalty_awards WHERE booking_id=?", Integer.class, BOOKING_ID)).isZero();
        assertThat(code(depart(ADMIN, ""))).isEqualTo(400);
        assertThat(code(depart(ADMIN, "Xe đã tới"))).isEqualTo(200);
        assertThat(code(explain(STAFF, "Sau trả phòng"))).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM booking_check_ins WHERE booking_id=? AND delay_reason='Khách chờ xe' AND late_reason='Xe đã tới'", Integer.class, BOOKING_ID)).isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loyalty_awards WHERE booking_id=?", Integer.class, BOOKING_ID)).isOne();
    }

    @Test
    void overdueStayIsHotelScopedAndOnlyOneReportWins() throws Exception {
        pay();
        org.mockito.Mockito.when(clock.instant()).thenReturn(checkout.minusHours(1).toInstant());
        assertThat(code(quick("confirm", STAFF, MANUAL))).isEqualTo(200);
        org.mockito.Mockito.when(clock.instant()).thenReturn(checkout.plusDays(1).toInstant());
        mvc.perform(get(OVERDUE)).andExpect(status().isUnauthorized());
        mvc.perform(get(OVERDUE).header("Authorization", auth(CUSTOMER))).andExpect(status().isForbidden());
        jdbc.update("UPDATE app_users SET staff_hotel_code='MK' WHERE id=?", STAFF);
        checkAlert(STAFF, false);
        assertThat(code(explain(STAFF, "Không đúng cơ sở"))).isEqualTo(403);
        jdbc.update("UPDATE app_users SET staff_hotel_code='SH' WHERE id=?", STAFF);
        checkAlert(STAFF, true);
        assertRace(explain(STAFF, "Chờ người nhà"), explain(ADMIN, "Chờ xe"), 204, 409);
    }
    // The CI database can also contain stays for other rooms on the same day.
    private static final String DESK_ROOM = "$.items[?(@.roomNumber == 'QA-ARRIVAL')]";

    private RequestBuilder depart(long actor, String reason) throws Exception {
        return post(STAYS + "/check-out").header("Authorization", auth(actor)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("bookingCode", "QA-ARRIVAL", "reason", reason)));
    }

    @Test
    void earlyDeskCheckoutAwardsPaidAmountAndAdvancesTierBeforeReturning() throws Exception {
        jdbc.update("UPDATE customer_profiles SET eligible_spend_total=7750000, tier_code='STANDARD', points_balance=7 WHERE user_id=?", CUSTOMER);
        pay();
        var now = checkout.minusDays(1).toInstant();
        org.mockito.Mockito.when(clock.instant()).thenReturn(now);
        assertThat(code(quick("confirm", STAFF, MANUAL))).isEqualTo(200);
        mvc.perform(depart(STAFF, "")).andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.state").value("CHECKED_OUT"));
        mvc.perform(get("/api/v1/customers/me/membership").header("Authorization", auth(CUSTOMER)))
                .andExpect(jsonPath("$.pointsBalance").value(232))
                .andExpect(jsonPath("$.tierCode").value("VIP"))
                .andExpect(jsonPath("$.eligibleSpendTotal").value(10000000))
                .andExpect(jsonPath("$.discountRate").value(0.1));
        assertThat(code(depart(ADMIN, ""))).isEqualTo(409);
        assertThat(lifecycle.complete(BOOKING_ID, checkout.toInstant())).isFalse();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM loyalty_awards a JOIN bookings b ON b.id=a.booking_id
                JOIN booking_check_ins c ON c.booking_id=b.id WHERE b.id=? AND a.points_awarded=225
                AND b.completed_at=c.checked_out_at AND a.awarded_at=c.checked_out_at AND b.end_at>b.completed_at
                """, Integer.class, BOOKING_ID)).isOne();
    }

    @Test
    void inconsistentPaymentRollsBackDepartureAndCompletion() throws Exception {
        pay();
        org.mockito.Mockito.when(clock.instant()).thenReturn(checkout.minusDays(1).toInstant());
        assertThat(code(quick("confirm", STAFF, MANUAL))).isEqualTo(200);
        jdbc.update("UPDATE payment_attempts SET requested_amount=requested_amount+1 WHERE booking_id=?", BOOKING_ID);
        assertThat(code(depart(STAFF, ""))).isEqualTo(409);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM bookings b JOIN booking_check_ins c ON b.id=c.booking_id
                WHERE b.id=? AND b.status='CONFIRMED' AND c.checked_out_at IS NULL
                """, Integer.class, BOOKING_ID)).isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loyalty_awards WHERE booking_id=?", Integer.class, BOOKING_ID)).isZero();
    }

    @Test
    void deskIsPrivateAndRequiresRealArrivalBeforeCheckout() throws Exception {
        mvc.perform(get(STAYS)).andExpect(status().isUnauthorized());
        mvc.perform(get(STAYS).header("Authorization", auth(CUSTOMER))).andExpect(status().isForbidden());
        assertThat(code(depart(CUSTOMER, "x"))).isEqualTo(403);
        assertThat(code(depart(ADMIN, ""))).isEqualTo(409);
        pay();
        mvc.perform(get(STAYS).param("date", stay.toString()).header("Authorization", auth(STAFF)))
                .andExpect(status().isOk()).andExpect(jsonPath(DESK_ROOM + ".bookingCode", contains("QA-ARRIVAL")));
        mvc.perform(get(STAYS).param("date", stay.minusDays(1).toString()).header("Authorization", auth(ADMIN)))
                .andExpect(status().isOk()).andExpect(jsonPath(DESK_ROOM).isEmpty());
    }

    @Test
    void cannotBypassTheArrivalDateAndMustJustifyEarlyArrivalAndLateDeparture() throws Exception {
        pay();
        var token = pass("TOO_EARLY");
        var early = Map.of("qrToken", token, "earlyReasonCode", "EARLY_TRANSPORT", "reason", "  Chuyến bay của khách đến sớm  ");
        var midnight = stay.atStartOfDay(HOTEL_ZONE).toInstant();
        org.mockito.Mockito.when(clock.instant()).thenReturn(midnight.minusSeconds(1));
        assertThat(code(quick("confirm", STAFF, early))).isEqualTo(409);
        org.mockito.Mockito.when(clock.instant()).thenReturn(midnight);
        mvc.perform(quick("lookup", STAFF, MANUAL)).andExpect(jsonPath("$.state").value("EARLY"))
                .andExpect(jsonPath("$.serverTime").value(midnight.toString()));
        assertThat(code(quick("confirm", STAFF, MANUAL))).isEqualTo(400);
        assertThat(code(quick("confirm", STAFF, Map.of("qrToken", token, "reason", "Khách đề nghị nhận sớm")))).isEqualTo(400);
        assertThat(code(quick("confirm", STAFF, Map.of("qrToken", token, "earlyReasonCode", "OTHER")))).isEqualTo(400);
        assertThat(code(quick("confirm", STAFF, Map.of("qrToken", token, "earlyReasonCode", "INVALID", "reason", "Khách đề nghị nhận sớm")))).isEqualTo(400);
        assertThat(code(quick("confirm", STAFF, Map.of("qrToken", token, "earlyReasonCode", "OTHER", "reason", "   ok   ")))).isEqualTo(400);
        assertThat(code(quick("confirm", ADMIN, Map.of("qrToken", token, "reason", "   ")))).isEqualTo(400);
        assertThat(code(quick("confirm", STAFF, early))).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loyalty_awards WHERE booking_id=?", Integer.class, BOOKING_ID)).isZero();
        mvc.perform(get(HISTORY).param("booking", "QA-ARRIVAL").param("date", stay.toString())
                        .param("roomId", "88001").param("customer", "88001").param("employee", "88003")
                        .param("type", "EARLY").param("status", "IN_HOUSE").header("Authorization", auth(ADMIN)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].bookingId").value(BOOKING_ID))
                .andExpect(jsonPath("$.items[0].customerId").value(CUSTOMER))
                .andExpect(jsonPath("$.items[0].physicalRoomId").value(88001))
                .andExpect(jsonPath("$.items[0].checkedInAt").value(midnight.toString()))
                .andExpect(jsonPath("$.items[0].type").value("EARLY"))
                .andExpect(jsonPath("$.items[0].source").value("QR"))
                .andExpect(jsonPath("$.items[0].checkedInBy").value(STAFF))
                .andExpect(jsonPath("$.items[0].earlyReasonCode").value("EARLY_TRANSPORT"))
                .andExpect(jsonPath("$.items[0].explanation").value("Chuyến bay của khách đến sớm"));
        org.mockito.Mockito.when(clock.instant()).thenReturn(checkout.toInstant().plusSeconds(1));
        assertThat(code(depart(ADMIN, " "))).isEqualTo(400);
        assertThat(lifecycle.complete(BOOKING_ID, checkout.toInstant())).isFalse();
        mvc.perform(depart(ADMIN, "  Chờ xe  ")).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CHECKED_OUT"));
        assertThat(code(depart(STAFF, "Thử lại"))).isEqualTo(409);
        mvc.perform(get(STAYS).header("Authorization", auth(ADMIN)))
                .andExpect(jsonPath(DESK_ROOM + ".earlyReason", contains("Chuyến bay của khách đến sớm")))
                .andExpect(jsonPath(DESK_ROOM + ".lateReason", contains("Chờ xe")))
                .andExpect(jsonPath(DESK_ROOM + ".checkedOutBy", contains("Arrival fixture")));
        mvc.perform(get(BOOKING + "/timeline").header("Authorization", auth(CUSTOMER)))
                .andExpect(jsonPath("$.checkIn.state").value("CHECKED_OUT"))
                .andExpect(jsonPath("$.checkIn.lateReason").doesNotExist());
        assertThat(lifecycle.complete(BOOKING_ID, checkout.toInstant().plusSeconds(5))).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loyalty_awards WHERE booking_id=?", Integer.class, BOOKING_ID)).isOne();
        mvc.perform(get(HISTORY).param("booking", "QA-ARRIVAL").param("employee", "88004")
                        .param("status", "CHECKED_OUT").header("Authorization", auth(ADMIN)))
                .andExpect(jsonPath("$.items[0].checkedOutBy").value(ADMIN))
                .andExpect(jsonPath("$.items[0].checkedOutAt").value(checkout.toInstant().plusSeconds(1).toString()))
                .andExpect(jsonPath("$.items[0].lateReason").value("Chờ xe"));
    }

    private static final String HISTORY = "/api/v1/admin/rooms/usage-history";

    @Test
    void adminHistoryIsReadOnlyAndUsesServerTimesAndOriginalRoom() throws Exception {
        mvc.perform(get(HISTORY)).andExpect(status().isUnauthorized());
        for (long actor : new long[]{CUSTOMER, STAFF})
            mvc.perform(get(HISTORY).header("Authorization", auth(actor))).andExpect(status().isForbidden());
        mvc.perform(delete(HISTORY).header("Authorization", auth(ADMIN))).andExpect(status().is4xxClientError());
        pay();
        Instant start = stay.atTime(12,0).atZone(HOTEL_ZONE).toInstant();
        org.mockito.Mockito.when(clock.instant()).thenReturn(start);
        var input=Map.of("bookingCode","QA-ARRIVAL","checkedInAt","2000-01-01T00:00:00Z","checkedInBy","1");
        assertThat(code(quick("confirm", STAFF, input))).isEqualTo(200);
        jdbc.update("UPDATE physical_rooms SET room_number='QA-RENUMBERED' WHERE id=88001");
        mvc.perform(get(HISTORY).param("room","QA-ARRIVAL").param("type","NORMAL")
                        .param("customer","Arrival fixture").header("Authorization",auth(ADMIN)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].checkedInAt").value(start.toString()))
                .andExpect(jsonPath("$.items[0].checkedInBy").value(STAFF))
                .andExpect(jsonPath("$.items[0].roomNumber").value("QA-ARRIVAL"))
                .andExpect(jsonPath("$.items[0].source").value("MANUAL"))
                .andExpect(jsonPath("$.items[0].earlyReasonCode").isEmpty());
        for (String filter : new String[]{"type","status","booking","date","employee","customer","room"}) {
            String value = switch(filter) {
                case "type" -> "EARLY";
                case "status" -> "CHECKED_OUT";
                case "date" -> stay.minusDays(1).toString();
                default -> "no-match";
            };
            mvc.perform(get(HISTORY).param("roomId","88001").param(filter,value).header("Authorization",auth(ADMIN)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        }
    }

    @Test
    void earlyArrivalRespectsMaintenanceAndExactCheckoutTimeNeedsNoReason() throws Exception {
        pay();
        var start = stay.atTime(12, 0).atZone(HOTEL_ZONE).toInstant();
        org.mockito.Mockito.when(clock.instant()).thenReturn(start.minusSeconds(3600));
        jdbc.update("""
                INSERT INTO room_blocks(physical_room_id, start_at, end_at, reason, created_by_user_id)
                VALUES (88001, ?, ?, 'QA', ?)
                """, java.sql.Timestamp.from(start.minusSeconds(7200)), java.sql.Timestamp.from(start), STAFF);
        mvc.perform(quick("confirm", STAFF, Map.of("bookingCode", "QA-ARRIVAL", "reason", "Đến sớm")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECK_IN_BLOCKED"));
        org.mockito.Mockito.when(clock.instant()).thenReturn(start);
        assertThat(code(quick("confirm", STAFF, MANUAL))).isEqualTo(200);
        org.mockito.Mockito.when(clock.instant()).thenReturn(checkout.toInstant());
        assertThat(code(depart(ADMIN, ""))).isEqualTo(200);
        assertThat(code(quick("confirm", STAFF, MANUAL))).isEqualTo(409);
    }

    @Test
    void anotherStayCannotUseThePhysicalRoomUntilDeskCheckoutEvenWhenOverdue() throws Exception {
        pay();
        var start = stay.atTime(12, 0).atZone(HOTEL_ZONE).toInstant();
        org.mockito.Mockito.when(clock.instant()).thenReturn(start);
        assertThat(code(quick("confirm", STAFF, MANUAL))).isEqualTo(200);
        jdbc.update("""
                INSERT INTO bookings(id,booking_code,customer_id,room_type_id,physical_room_id,guest_count,
                    start_at,end_at,hold_expires_at,base_amount,discount_amount,payable_amount)
                VALUES (88010,'QA-NEXT',?,88001,88001,2,?,?,now() + interval '15 minutes',2500000,250000,2250000)
                """, CUSTOMER, checkout.plusHours(2), checkout.plusDays(3));
        mvc.perform(post("/api/v1/payments/demo").header("Authorization", auth(CUSTOMER)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("bookingCode", "QA-NEXT", "idempotencyKey", "desk-next"))))
                .andExpect(status().isOk());
        org.mockito.Mockito.when(clock.instant()).thenReturn(checkout.plusDays(1).toInstant());
        var next = Map.of("bookingCode", "QA-NEXT");
        assertThat(code(explain(STAFF, "Khách vẫn đang ở phòng"))).isEqualTo(204);
        mvc.perform(quick("confirm", STAFF, next)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROOM_OCCUPIED"));
        mvc.perform(get(STAYS).header("Authorization", auth(ADMIN)))
                .andExpect(jsonPath(DESK_ROOM + ".bookingCode", contains("QA-ARRIVAL", "QA-NEXT")));
        assertRace(depart(ADMIN, "Chờ hành lý"), depart(STAFF, "Chờ hành lý"), 200, 409);
        assertThat(jdbc.queryForObject("SELECT points_balance FROM customer_profiles WHERE user_id=?", Long.class, CUSTOMER)).isEqualTo(225L);
        mvc.perform(quick("confirm", STAFF, next)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROOM_NOT_CLEAN"));
        String jobs = "/api/v1/staff/housekeeping";
        String task = jobs + "/" + BOOKING_ID;
        mvc.perform(get(jobs).header("Authorization", auth(STAFF))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].roomNumber").value("QA-ARRIVAL"));
        assertThat(code(post(task + "/start").header("Authorization", auth(CUSTOMER)))).isEqualTo(403);
        assertThat(code(post(task + "/finish").header("Authorization", auth(STAFF)))).isEqualTo(409);
        assertRace(post(task + "/start").header("Authorization", auth(STAFF)),
                post(task + "/start").header("Authorization", auth(ADMIN)), 204, 409);
        mvc.perform(quick("lookup", ADMIN, next)).andExpect(jsonPath("$.state").value("CLEANING"));
        assertThat(code(post(task + "/finish").header("Authorization", auth(ADMIN)))).isEqualTo(204);
        assertThat(code(post(task + "/finish").header("Authorization", auth(ADMIN)))).isEqualTo(409);
        assertThat(code(quick("confirm", STAFF, next))).isEqualTo(200);
    }

    @Test
    void earlyArrivalRequiresAnActiveRoomAndSerializesQrAndManualEntries() throws Exception {
        pay();
        var token = pass("TOO_EARLY");
        var start = stay.atTime(12, 0).atZone(HOTEL_ZONE).toInstant();
        org.mockito.Mockito.when(clock.instant()).thenReturn(start.minusSeconds(7200));
        var manual = Map.of("bookingCode", "QA-ARRIVAL", "earlyReasonCode", "GUEST_REQUEST", "reason", "Khách đến từ sân bay");
        var qr = Map.of("qrToken", token, "earlyReasonCode", "OTHER", "reason", "Đã kiểm tra phòng trống");
        jdbc.update("UPDATE physical_rooms SET is_active=false WHERE id=88001");
        mvc.perform(quick("confirm", STAFF, manual)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHECK_IN_BLOCKED"));
        jdbc.update("UPDATE physical_rooms SET is_active=true WHERE id=88001");
        assertRace(quick("confirm", STAFF, manual), quick("confirm", ADMIN, qr), 200, 409);
        mvc.perform(get(HISTORY).param("booking","QA-ARRIVAL").param("type","EARLY").header("Authorization",auth(ADMIN)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get(HISTORY).param("booking","QA-ARRIVAL").param("date",stay.plusDays(1).toString())
                        .header("Authorization",auth(ADMIN)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void staffCannotUseQrCodeOrDeskActionsAtAnotherHotelEvenWithAnExistingToken() throws Exception {
        pay();
        var qr = Map.of("qrToken", pass("TOO_EARLY"));
        org.mockito.Mockito.when(clock.instant()).thenReturn(stay.atTime(13, 0).atZone(HOTEL_ZONE).toInstant());
        String token = auth(STAFF);
        mvc.perform(get(BOOKING).header("Authorization", token)).andExpect(status().isOk());
        jdbc.update("UPDATE app_users SET staff_hotel_code='MK' WHERE id=?", STAFF);
        mvc.perform(get(BOOKING).header("Authorization", token)).andExpect(status().isForbidden());
        mvc.perform(get(BOOKING + "/confirmation.pdf").header("Authorization", token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/staff/bookings/search").param("bookingCode", "QA-ARRIVAL")
                .header("Authorization", token)).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(STAYS).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.bookingCode == 'QA-ARRIVAL')]").isEmpty());
        for (var input : java.util.List.of(qr, MANUAL)) {
            mvc.perform(quick("lookup", STAFF, input)).andExpect(status().isForbidden());
            mvc.perform(quick("confirm", STAFF, input)).andExpect(status().isForbidden());
        }
        mvc.perform(quick("confirm", ADMIN, qr)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/staff/operations/QA-ARRIVAL/folio").header("Authorization", token))
                .andExpect(status().isForbidden());
        mvc.perform(depart(STAFF, "")).andExpect(status().isForbidden());
        jdbc.update("UPDATE app_users SET staff_hotel_code='SH' WHERE id=?", STAFF);
        mvc.perform(depart(STAFF, "")).andExpect(status().isOk());
    }

    @Test
    void sameQrCanOnlyReadTheOriginalVisitAfterArrivalAndDeparture() throws Exception {
        pay();
        openStay();
        var now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusNanos(123456789);
        org.mockito.Mockito.when(clock.instant()).thenReturn(now);
        var qr = Map.of("qrToken", pass("READY"));
        var arrival = mvc.perform(quick("confirm", STAFF, qr)).andExpect(status().isOk())
                .andReturn().getResponse();
        String in = json.readTree(arrival.getContentAsString()).get("checkedInAt").asString();
        mvc.perform(quick("lookup", ADMIN, qr)).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CHECKED_IN")).andExpect(jsonPath("$.checkedInAt").value(in));
        mvc.perform(quick("confirm", ADMIN, qr)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_CHECKED_IN"));
        org.mockito.Mockito.when(clock.instant()).thenReturn(now.plusSeconds(60));
        var departure = mvc.perform(depart(ADMIN, "")).andExpect(status().isOk()).andReturn().getResponse();
        String out = json.readTree(departure.getContentAsString()).get("checkedOutAt").asString();
        mvc.perform(depart(STAFF, "")).andExpect(status().isConflict());
        mvc.perform(quick("confirm", STAFF, qr)).andExpect(status().isConflict());
        mvc.perform(quick("lookup", STAFF, qr)).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CHECKED_OUT"))
                .andExpect(jsonPath("$.checkedInAt").value(in)).andExpect(jsonPath("$.checkedOutAt").value(out));
        mvc.perform(get(HISTORY).param("booking","QA-ARRIVAL").header("Authorization",auth(ADMIN)))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].checkedInBy").value(STAFF))
                .andExpect(jsonPath("$.items[0].checkedOutBy").value(ADMIN));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loyalty_awards WHERE booking_id=?", Integer.class, BOOKING_ID)).isOne();
    }

    @Test
    void manualAndQrCheckInSerializeOnTheSameBooking() throws Exception {
        pay();
        openStay();
        assertRace(quick("confirm", STAFF, Map.of("qrToken", pass("READY"))), quick("confirm", ADMIN, MANUAL), 200, 409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM booking_check_ins WHERE booking_id=?", Integer.class, BOOKING_ID)).isOne();
    }

    @Test
    void staffCannotReceiveUnpaidExpiredOrCancelledStays() throws Exception {
        openStay();
        for (var state : new String[]{"PENDING_PAYMENT", "EXPIRED", "CANCELLED", "CONFIRMED"}) {
            jdbc.update("UPDATE bookings SET status=? WHERE id=?", state, BOOKING_ID);
            mvc.perform(get(BOOKING + "/timeline").header("Authorization", auth(CUSTOMER)))
                    .andExpect(jsonPath("$.checkIn.qrToken").isEmpty());
            assertThat(code(quick("confirm", STAFF, MANUAL))).isEqualTo(409);
        }
    }

    @Test
    void paidStayRecheckedAtConfirmationEvenAfterSuccessfulLookup() throws Exception {
        pay();
        openStay();
        var qr = Map.of("qrToken", pass("READY"));
        assertThat(code(quick("lookup", STAFF, qr))).isEqualTo(200);
        jdbc.update("UPDATE bookings SET status='CANCELLED', cancelled_at=now() WHERE id=?", BOOKING_ID);
        assertThat(code(quick("confirm", STAFF, qr))).isEqualTo(409);
        jdbc.update("""
                UPDATE bookings SET status='CONFIRMED', cancelled_at=NULL, start_at=now()-interval '2 days', end_at=now()
                WHERE id=?
                """, BOOKING_ID);
        mvc.perform(quick("lookup", ADMIN, MANUAL)).andExpect(jsonPath("$.state").value("CLOSED"));
        assertThat(code(quick("confirm", ADMIN, MANUAL))).isEqualTo(409);
    }

    private static final String FOLIO=BOOKING+"/folio", DESK="/api/v1/staff/operations/QA-ARRIVAL";

    private RequestBuilder send(String path, long actor, Object body) throws Exception {
        return post(path).header("Authorization",auth(actor)).contentType("application/json")
                .content(json.writeValueAsString(body));
    }

    private void arrive() throws Exception {
        pay();
        org.mockito.Mockito.when(clock.instant()).thenReturn(checkout.minusDays(1).toInstant());
        mvc.perform(quick("confirm", STAFF, MANUAL)).andExpect(status().isOk());
    }

    @Test
    void roomServiceChecksOwnerPriceTransitionsAndConcurrentCashCollection() throws Exception {
        var order=Map.of("key",java.util.UUID.randomUUID(),"menuId",1,"quantity",2,"unitPrice",120000,"note","7h");
        assertThat(code(send(FOLIO+"/orders",CUSTOMER,order))).isEqualTo(404);
        arrive();
        assertThat(code(get(FOLIO).header("Authorization",auth(OTHER)))).isEqualTo(404);
        assertThat(code(send(FOLIO+"/orders",OTHER,order))).isEqualTo(404);
        assertThat(code(send(FOLIO+"/orders",STAFF,order))).isEqualTo(403);
        assertThat(code(send(FOLIO+"/orders",CUSTOMER,Map.of("key",java.util.UUID.randomUUID(),"menuId",1,
                "quantity",1,"unitPrice",1,"note","")))).isEqualTo(409);
        assertRace(send(FOLIO+"/orders",CUSTOMER,order),send(FOLIO+"/orders",CUSTOMER,order),204,409);
        mvc.perform(get("/api/v1/staff/operations").header("Authorization",auth(STAFF))).andExpect(status().isOk());
        long id=jdbc.queryForObject("SELECT id FROM stay_orders WHERE booking_id=?",Long.class,BOOKING_ID);
        var path=DESK+"/orders/"+id;
        assertThat(code(post(path+"/deliver").header("Authorization",auth(STAFF)))).isEqualTo(409);
        assertThat(code(depart(STAFF,""))).isEqualTo(409);
        assertThat(code(post(path+"/accept").header("Authorization",auth(STAFF)))).isEqualTo(204);
        assertThat(code(post(FOLIO+"/orders/"+id+"/cancel").header("Authorization",auth(CUSTOMER)))).isEqualTo(409);
        assertThat(code(post(path+"/deliver").header("Authorization",auth(ADMIN)))).isEqualTo(204);
        assertThat(code(post(path+"/void").header("Authorization",auth(ADMIN)))).isEqualTo(409);
        mvc.perform(get(FOLIO).header("Authorization",auth(CUSTOMER))).andExpect(jsonPath("$.balance").value(240000));
        assertThat(code(depart(STAFF,""))).isEqualTo(409);
        var bill=Map.of("amount",240000,"lineIds",java.util.List.of(id));
        assertThat(code(send(DESK+"/cash",CUSTOMER,bill))).isEqualTo(403);
        assertThat(code(send(DESK+"/cash",STAFF,Map.of("amount",240000,"lineIds",java.util.List.of(id+1))))).isEqualTo(409);
        assertRace(send(DESK+"/cash",STAFF,bill),send(DESK+"/cash",ADMIN,bill),204,409);
        assertThat(code(depart(STAFF,""))).isEqualTo(200);
        assertThat(code(send(FOLIO+"/orders",CUSTOMER,order))).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT points_balance FROM customer_profiles WHERE user_id=?",Long.class,CUSTOMER)).isEqualTo(225);
        mvc.perform(get(FOLIO).header("Authorization",auth(CUSTOMER))).andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.serviceTotal").value(240000)).andExpect(jsonPath("$.roomPaid").value(2250000));
    }

    private RequestBuilder serviceIpn(String ref,String amount,String response) throws Exception {
        var values=new java.util.TreeMap<>(Map.of("vnp_TxnRef",ref,"vnp_TmnCode","QATEST01","vnp_Amount",amount,
                "vnp_ResponseCode",response,"vnp_TransactionStatus",response,"vnp_TransactionNo","00".equals(response)?"7999913":"0"));
        String data=values.entrySet().stream().map(e->e.getKey()+"="+e.getValue()).collect(java.util.stream.Collectors.joining("&"));
        var mac=javax.crypto.Mac.getInstance("HmacSHA512");
        mac.init(new javax.crypto.spec.SecretKeySpec("stay-unit-test-only-not-a-real-credential".getBytes(),"HmacSHA512"));
        var request=get("/api/v1/payments/vnpay/ipn").param("vnp_SecureHash",java.util.HexFormat.of().formatHex(mac.doFinal(data.getBytes())));
        values.forEach(request::param);
        return request;
    }

    @Test
    void servicePaymentRequiresSignedIpnAndDoesNotRepayRoom() throws Exception {
        arrive();
        var extra=Map.of("key",java.util.UUID.randomUUID(),"category","MINIBAR","title","Nước suối","quantity",2,"unitPrice",15000,"note","");
        assertThat(code(send(DESK+"/charges",STAFF,extra))).isEqualTo(204);
        long id=jdbc.queryForObject("SELECT id FROM stay_orders WHERE booking_id=?",Long.class,BOOKING_ID);
        var bill=Map.of("amount",30000,"lineIds",java.util.List.of(id));
        String link=FOLIO+"/vnpay";
        assertThat(code(send(link,OTHER,bill))).isEqualTo(404);
        mvc.perform(send(link,CUSTOMER,bill)).andExpect(status().isOk()).andExpect(jsonPath("$.paymentUrl").isNotEmpty());
        assertThat(code(send(link,CUSTOMER,bill))).isEqualTo(200);
        String ref=jdbc.queryForObject("SELECT reference FROM folio_payments WHERE booking_id=?",String.class,BOOKING_ID);
        assertThat(code(send(DESK+"/cash",ADMIN,bill))).isEqualTo(409);
        mvc.perform(get("/api/v1/payments/vnpay/ipn").param("vnp_TxnRef",ref)).andExpect(jsonPath("$.RspCode").value("97"));
        mvc.perform(serviceIpn(ref,"300","00")).andExpect(jsonPath("$.RspCode").value("04"));
        assertThat(code(depart(STAFF,""))).isEqualTo(409);
        mvc.perform(serviceIpn(ref,"3000000","24")).andExpect(jsonPath("$.RspCode").value("00"));
        assertThat(code(send(link,CUSTOMER,bill))).isEqualTo(200);
        ref=jdbc.queryForObject("SELECT reference FROM folio_payments WHERE booking_id=? AND status='PENDING'",String.class,BOOKING_ID);
        mvc.perform(serviceIpn(ref,"3000000","00")).andExpect(jsonPath("$.RspCode").value("00"));
        mvc.perform(serviceIpn(ref,"3000000","00")).andExpect(jsonPath("$.RspCode").value("02"));
        assertThat(code(send(DESK+"/cash",ADMIN,bill))).isEqualTo(409);
        assertThat(code(depart(STAFF,""))).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payment_attempts WHERE booking_id=?",Integer.class,BOOKING_ID)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT points_balance FROM customer_profiles WHERE user_id=?",Long.class,CUSTOMER)).isEqualTo(225);
    }

    private RequestBuilder feedback(long actor, byte[] photo) {
        return multipart(BOOKING+"/review").file("photos",photo).param("rating","5").param("body","Phòng rất sạch.")
                .header("Authorization",auth(actor));
    }

    @Test
    void onlyCheckoutOwnerCanReviewOnceAndModerationProtectsPublicPhotos() throws Exception {
        arrive();
        var png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(20,20,1),"png",png);
        byte[] picture=png.toByteArray();
        assertThat(code(feedback(CUSTOMER,picture))).isEqualTo(409);
        assertThat(code(depart(STAFF,""))).isEqualTo(200);
        assertThat(code(feedback(OTHER,picture))).isEqualTo(404);
        assertThat(code(feedback(STAFF,picture))).isEqualTo(403);
        assertThat(code(feedback(CUSTOMER,new byte[]{1,2,3}))).isEqualTo(400);
        assertRace(feedback(CUSTOMER,picture),feedback(CUSTOMER,picture),204,409);
        long id=jdbc.queryForObject("SELECT id FROM stay_reviews WHERE booking_id=?",Long.class,BOOKING_ID);
        String admin="/api/v1/admin/reviews/"+id;
        String photo="/api/v1/reviews/"+id+"/photos/0";
        String room="/api/v1/rooms/88001/reviews";
        mvc.perform(get(room)).andExpect(status().isOk()).andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.average").value(5)).andExpect(jsonPath("$.items[0].photos").value(1))
                .andExpect(jsonPath("$.items[0].bookingCode").doesNotExist()).andExpect(jsonPath("$.items[0].customerId").doesNotExist());
        mvc.perform(get(photo)).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        assertThat(code(send(admin+"/reply",STAFF,Map.of("text","abc")))).isEqualTo(403);
        assertThat(code(send(admin+"/visibility",STAFF,Map.of("hidden",true)))).isEqualTo(403);
        jdbc.update("UPDATE user_roles SET role_id=(SELECT id FROM roles WHERE code='CSKH') WHERE user_id=?", OTHER);
        assertThat(code(send(admin+"/reply",OTHER,Map.of("text","CSKH đã tiếp nhận")))).isEqualTo(204);
        mvc.perform(get(room)).andExpect(jsonPath("$.items[0].reply").value("CSKH đã tiếp nhận"));
        assertThat(code(send(admin+"/reply",ADMIN,Map.of("text","Cảm ơn")))).isEqualTo(204);
        mvc.perform(get(room)).andExpect(jsonPath("$.items[0].reply").value("Cảm ơn"));
        assertThat(code(send(admin+"/visibility",OTHER,Map.of("hidden",true)))).isEqualTo(204);
        mvc.perform(get(room)).andExpect(jsonPath("$.count").value(0)).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(photo)).andExpect(status().isNotFound());
        mvc.perform(get(BOOKING+"/review").header("Authorization",auth(CUSTOMER))).andExpect(jsonPath("$[0].hidden").value(true));
        assertThat(code(send(admin+"/visibility",ADMIN,Map.of("hidden",false)))).isEqualTo(204);
        mvc.perform(get(photo)).andExpect(status().isOk());
    }

    @Test
    void abandonedServicePaymentRequiresAdminVerificationAfterExpiry() throws Exception {
        arrive();
        assertThat(code(send(DESK+"/charges",ADMIN,Map.of("key",java.util.UUID.randomUUID(),"category","EXTRA",
                "title","Phụ thu","quantity",1,"unitPrice",25000,"note","")))).isEqualTo(204);
        long id=jdbc.queryForObject("SELECT id FROM stay_orders WHERE booking_id=?",Long.class,BOOKING_ID);
        var bill=Map.of("amount",25000,"lineIds",java.util.List.of(id));
        assertThat(code(send(FOLIO+"/vnpay",CUSTOMER,bill))).isEqualTo(200);
        long receipt=jdbc.queryForObject("SELECT id FROM folio_payments WHERE booking_id=?",Long.class,BOOKING_ID);
        var release="/api/v1/admin/folio/QA-ARRIVAL/"+receipt+"/release";
        assertThat(code(post(release).header("Authorization",auth(ADMIN)))).isEqualTo(409);
        org.mockito.Mockito.when(clock.instant()).thenReturn(checkout.minusDays(1).plusHours(1).toInstant());
        assertThat(code(post(release).header("Authorization",auth(STAFF)))).isEqualTo(403);
        assertThat(code(send(DESK+"/cash",STAFF,bill))).isEqualTo(409);
        assertThat(code(post(release).header("Authorization",auth(ADMIN)))).isEqualTo(204);
        assertThat(code(send(DESK+"/cash",STAFF,bill))).isEqualTo(204);
        String ref=jdbc.queryForObject("SELECT reference FROM folio_payments WHERE id=?",String.class,receipt);
        mvc.perform(serviceIpn(ref,"2500000","00")).andExpect(jsonPath("$.RspCode").value("00"));
        assertThat(jdbc.queryForObject("SELECT status FROM folio_payments WHERE id=?",String.class,receipt)).isEqualTo("REVIEW_REQUIRED");
        assertThat(code(depart(STAFF,""))).isEqualTo(409);
        String audit="/api/v1/admin/payment-reconciliation";
        mvc.perform(get(audit).header("Authorization",auth(ADMIN))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].reference",org.hamcrest.Matchers.hasItem(ref)));
        String resolve=audit+"/services/"+receipt+"/resolve";
        var note=Map.of("note","Đã kiểm tra và xử lý giao dịch tại quầy.");
        assertThat(code(send(resolve,STAFF,note))).isEqualTo(403);
        assertThat(code(send(resolve,ADMIN,note))).isEqualTo(204);
        assertThat(code(send(resolve,ADMIN,note))).isEqualTo(409);
        assertThat(code(depart(STAFF,""))).isEqualTo(200);
    }

    private RequestBuilder menuPhoto(long actor, Map<String, ?> item, byte[] photo) {
        return multipart("/api/v1/admin/service-menu")
                .file(new org.springframework.mock.web.MockMultipartFile("item", "item.json", "application/json", json.writeValueAsBytes(item)))
                .file("image", photo).header("Authorization", auth(actor));
    }

    @Test
    void onlyAdminCanAttachServicePhotosAndExistingPricesRemainIndependent() throws Exception {
        arrive();
        var path="/api/v1/admin/service-menu";
        var item=new java.util.HashMap<String,Object>(Map.of("category","DRINK","title","QA-Arrival-Tea","unitPrice",22000,"active",true));
        var png=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(800,400,1),"png",png);
        assertThat(code(menuPhoto(CUSTOMER,item,png.toByteArray()))).isEqualTo(403);
        assertThat(code(menuPhoto(STAFF,item,png.toByteArray()))).isEqualTo(403);
        assertThat(code(menuPhoto(ADMIN,item,new byte[]{1,2,3}))).isEqualTo(400);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM service_menu WHERE title='QA-Arrival-Tea'",Long.class)).isZero();
        assertThat(code(menuPhoto(ADMIN,item,png.toByteArray()))).isEqualTo(204);
        var image=jdbc.queryForObject("SELECT image_jpeg FROM service_menu WHERE title='QA-Arrival-Tea'",byte[].class);
        assertThat(javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(image)).getWidth()).isEqualTo(640);
        String encoded=java.util.Base64.getEncoder().encodeToString(image);
        String photo="$[?(@.title == 'QA-Arrival-Tea')].imageJpeg";
        mvc.perform(get(path).header("Authorization",auth(ADMIN))).andExpect(jsonPath(photo,contains(encoded)));
        mvc.perform(get(FOLIO+"/menu").header("Authorization",auth(CUSTOMER))).andExpect(jsonPath(photo,contains(encoded)));
        item.put("id",jdbc.queryForObject("SELECT id FROM service_menu WHERE title='QA-Arrival-Tea'",Long.class));
        item.put("unitPrice",25000);
        assertThat(code(send(path,ADMIN,item))).isEqualTo(204);
        mvc.perform(get(FOLIO+"/menu").header("Authorization",auth(CUSTOMER))).andExpect(jsonPath(photo,contains(encoded)));
        item.put("removeImage",true);
        assertThat(code(send(path,ADMIN,item))).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT image_jpeg IS NULL FROM service_menu WHERE id=?",Boolean.class,item.get("id"))).isTrue();
    }

    @Test
    void catalogPricesAreSnapshotsAndVoidingCannotRemoveDeliveredGuestOrders() throws Exception {
        arrive();
        var path="/api/v1/admin/service-menu";
        var item=Map.of("category","DRINK","title","QA-Arrival-Tea","unitPrice",22000,"active",true);
        assertThat(code(send(path,STAFF,item))).isEqualTo(403);
        assertThat(code(send(path,ADMIN,item))).isEqualTo(204);
        long menuId=jdbc.queryForObject("SELECT id FROM service_menu WHERE title='QA-Arrival-Tea'",Long.class);
        var input=Map.of("key",java.util.UUID.randomUUID(),"menuId",menuId,"quantity",1,"unitPrice",22000,"note","");
        assertThat(code(send(FOLIO+"/orders",CUSTOMER,input))).isEqualTo(204);
        long id=jdbc.queryForObject("SELECT id FROM stay_orders WHERE booking_id=?",Long.class,BOOKING_ID);
        assertThat(code(send(path,ADMIN,Map.of("id",menuId,"category","DRINK","title","QA-Arrival-Tea",
                "unitPrice",25000,"active",false)))).isEqualTo(204);
        mvc.perform(get(FOLIO).header("Authorization",auth(CUSTOMER))).andExpect(jsonPath("$.lines[0].unitPrice").value(22000));
        assertThat(code(post(FOLIO+"/orders/"+id+"/cancel").header("Authorization",auth(CUSTOMER)))).isEqualTo(204);
        var extra=Map.of("key",java.util.UUID.randomUUID(),"category","EXTRA","title","Test","quantity",1,"unitPrice",20000,"note","");
        assertThat(code(send(DESK+"/charges",STAFF,extra))).isEqualTo(204);
        long manual=jdbc.queryForObject("SELECT id FROM stay_orders WHERE booking_id=? AND menu_id IS NULL",Long.class,BOOKING_ID);
        assertThat(code(post(DESK+"/orders/"+manual+"/void").header("Authorization",auth(STAFF)))).isEqualTo(204);
        assertThat(code(depart(STAFF,""))).isEqualTo(200);
    }

    private void openStay() {
        jdbc.update("UPDATE bookings SET start_at=now()-interval '1 hour' WHERE id=?", BOOKING_ID);
    }

    private String pass(String state) throws Exception {
        var response = mvc.perform(get(BOOKING + "/timeline").header("Authorization", auth(CUSTOMER)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.checkIn.state").value(state)).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).get("checkIn").get("qrToken").asString();
    }

    private RequestBuilder quick(String operation, long actor, Map<String, String> body) throws Exception {
        return post(QUICK + operation).header("Authorization", auth(actor)).contentType("application/json")
                .content(json.writeValueAsString(body));
    }

    private void assertTerminal(String state) throws Exception {
        mvc.perform(get(BOOKING + "/timeline").header("Authorization", auth(CUSTOMER)))
                .andExpect(jsonPath("$.milestones[1].stage").value(state))
                .andExpect(jsonPath("$.eligibility.allowed").value(false));
    }

    private void assertRace(RequestBuilder first, RequestBuilder second, int success, int conflict) throws Exception {
        var left = CompletableFuture.supplyAsync(() -> code(first));
        var right = CompletableFuture.supplyAsync(() -> code(second));
        assertThat(new int[]{left.get(15, TimeUnit.SECONDS), right.get(15, TimeUnit.SECONDS)}).containsExactlyInAnyOrder(success, conflict);
    }

    private long create() throws Exception {
        var response = mvc.perform(submit(CUSTOMER, stay.atTime(13, 0).toString())).andReturn().getResponse();
        assertThat(response.getStatus()).withFailMessage(response.getContentAsString()).isEqualTo(201);
        return json.readTree(response.getContentAsString()).get("id").asLong();
    }

    private void pay() throws Exception {
        mvc.perform(post("/api/v1/payments/demo").header("Authorization", auth(CUSTOMER)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("bookingCode", "QA-ARRIVAL", "idempotencyKey", "arrivals-qa"))))
                .andExpect(status().isOk());
    }

    private RequestBuilder submit(long actor, String arrival) throws Exception {
        return post(BOOKING + "/check-in-requests").header("Authorization", auth(actor)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("estimatedArrival", arrival, "arrivalNote", "Đến cùng gia đình")));
    }

    private RequestBuilder review(long id, long actor, String decision, String reason) throws Exception {
        return post(QUEUE + "/" + id + "/review").header("Authorization", auth(actor)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("decision", decision, "rejectionReason", reason)));
    }

    private RequestBuilder cancel(long id, long actor) { return post(BOOKING + "/check-in-requests/" + id + "/cancel").header("Authorization", auth(actor)); }

    private int code(RequestBuilder request) {
        try { return mvc.perform(request).andReturn().getResponse().getStatus(); }
        catch (Exception error) { throw new IllegalStateException(error); }
    }

    private void user(long id, String role) {
        jdbc.update("INSERT INTO app_users(id,email,password_hash,full_name) VALUES (?,?,?,?)",
                id, "arrival-" + id + "@test.invalid", "unused", "Arrival fixture");
        jdbc.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code=?", id, role);
        if ("STAFF".equals(role)) jdbc.update("UPDATE app_users SET staff_hotel_code='SH' WHERE id=?", id);
    }

    private String auth(long id) { return "Bearer " + jwt.issue(users.findById(id).orElseThrow()).accessToken(); }
}
