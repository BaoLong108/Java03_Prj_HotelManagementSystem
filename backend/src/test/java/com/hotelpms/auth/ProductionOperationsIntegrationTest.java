package com.hotelpms.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.hotelpms.auth.config.ProductionAdminBootstrap;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.test.context.support.AbstractTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@ActiveProfiles("prod")
@SpringBootTest(properties = {
        "app.auth.rate-limit.enabled=true", "app.admin-bootstrap.enabled=true",
        "app.admin-bootstrap.email=production-operator@example.test",
        "app.admin-bootstrap.password=OperatorFixturePassword123!",
        "app.admin-bootstrap.name=QA Production Operator",
        "app.jwt.secret=production-test-fixture-signing-key-at-least-32-characters",
        "app.booking.scheduler.enabled=false", "app.loyalty.scheduler.enabled=false"
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners(listeners = ProductionOperationsIntegrationTest.Cleanup.class,
        mergeMode = TestExecutionListeners.MergeMode.MERGE_WITH_DEFAULTS)
class ProductionOperationsIntegrationTest {
    private static final String STAFF = "/api/v1/admin/staff";
    private static final String DASHBOARD = "/api/v1/staff/dashboard";
    private static EmbeddedPostgres postgres;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired ProductionAdminBootstrap bootstrap;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) throws IOException {
        postgres = EmbeddedPostgres.builder().setPort(0).start();
        properties.add("spring.datasource.url", () -> postgres.getJdbcUrl("postgres", "postgres"));
        properties.add("spring.datasource.username", () -> "postgres");
        properties.add("spring.datasource.password", () -> "postgres");
    }

    public static class Cleanup extends AbstractTestExecutionListener {
        @Override public int getOrder() { return 1000; }
        @Override public void afterTestClass(TestContext context) throws IOException {
            if (postgres != null) postgres.close();
        }
    }

    @Test
    void upgradesLegacyFixturesWithoutRemovingHistoricalActorsAndCreatesOnlyTheRequestedAdmin() throws Exception {
        assertThat(jdbc.queryForList("""
                SELECT is_active FROM app_users WHERE email IN ('admin@hotel.dev', 'staff@hotel.dev')
                """, Boolean.class)).containsExactly(false, false);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM room_blocks b JOIN app_users u ON u.id = b.created_by_user_id
                WHERE u.email = 'admin@hotel.dev'
                """, Long.class)).isPositive();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app_users WHERE email LIKE '%@hotel-pms.test'", Long.class)).isZero();
        String admin = operator();
        long legacyStaff = jdbc.queryForObject("SELECT id FROM app_users WHERE email = 'staff@hotel.dev'", Long.class);
        mvc.perform(get(STAFF).header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.email == 'staff@hotel.dev')]").isEmpty());
        mvc.perform(patch(STAFF + "/" + legacyStaff + "/active").header("Authorization", admin)
                        .contentType("application/json").content("{\"active\":true}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Transactional
    void productionStartupDisablesDemoAccountsRestoredFromADevelopmentDatabase() {
        jdbc.update("""
                INSERT INTO app_users(email, password_hash, full_name)
                VALUES ('staff@hotel-pms.test', 'fixture-unused', 'Demo Staff')
                """);
        bootstrap.run(new DefaultApplicationArguments());
        assertThat(jdbc.queryForObject("SELECT is_active FROM app_users WHERE email = 'staff@hotel-pms.test'",
                Boolean.class)).isFalse();
    }

    @Test
    void staffManagementAuditsChangesAndRevokesAccessUntilReactivated() throws Exception {
        String admin = operator();
        String email = "staff-operation@example.test";
        String body = json.writeValueAsString(Map.of(
                "fullName", "QA Staff", "email", email, "password", "StaffFixturePassword123!"));
        mvc.perform(get(DASHBOARD)).andExpect(status().isUnauthorized());
        String created = mvc.perform(post(STAFF).header("Authorization", admin)
                        .contentType("application/json").content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).get("id").asLong();
        String staff = login(email, "StaffFixturePassword123!");
        mvc.perform(get(DASHBOARD).header("Authorization", staff)).andExpect(status().isOk())
                .andExpect(jsonPath("$.arrivals").isNumber()).andExpect(jsonPath("$.waitingConversations").doesNotExist());
        mvc.perform(get(DASHBOARD).header("Authorization", admin)).andExpect(jsonPath("$.waitingConversations").isNumber());
        mvc.perform(get("/api/v1/staff/support/conversations").header("Authorization", staff)).andExpect(status().isForbidden());
        mvc.perform(get(STAFF).header("Authorization", staff)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/payment-reconciliation").header("Authorization", staff))
                .andExpect(status().isForbidden());

        mvc.perform(patch(STAFF + "/" + id + "/active").header("Authorization", admin)
                        .contentType("application/json").content("{\"active\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mvc.perform(get(DASHBOARD).header("Authorization", staff)).andExpect(status().isUnauthorized());
        mvc.perform(patch(STAFF + "/" + id + "/active").header("Authorization", admin)
                        .contentType("application/json").content("{\"active\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        mvc.perform(get(STAFF + "/audit").header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].action").value("UNLOCKED"))
                .andExpect(jsonPath("$.items[1].action").value("LOCKED"))
                .andExpect(jsonPath("$.items[2].action").value("CREATED"));
        mvc.perform(get(DASHBOARD).header("Authorization", login(email, "StaffFixturePassword123!")))
                .andExpect(status().isOk());
    }

    @Test
    void adminCanProvisionCustomerCareWithoutGrantingFrontDeskOrAdminAccess() throws Exception {
        String admin = operator();
        var details = Map.of("fullName", "QA Support", "email", "support-operation@example.test",
                "password", "SupportFixturePassword123!", "role", "CSKH");
        mvc.perform(post(STAFF).header("Authorization", admin).contentType("application/json")
                .content(json.writeValueAsString(details).replace("CSKH", "ADMIN"))).andExpect(status().isBadRequest());
        var created = mvc.perform(post(STAFF).header("Authorization", admin).contentType("application/json")
                .content(json.writeValueAsString(details))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CSKH")).andExpect(jsonPath("$.hotelCode").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).get("id").asLong();
        String care = login(details.get("email"), details.get("password"));
        mvc.perform(get(STAFF).header("Authorization", admin)).andExpect(jsonPath("$.items[?(@.role == 'CSKH')]").isNotEmpty());
        for (String path : new String[]{STAFF, DASHBOARD, "/api/v1/staff/stays", "/api/v1/admin/service-menu",
                "/api/v1/admin/support/faqs", "/api/v1/bookings", "/api/v1/admin/customers"}) {
            mvc.perform(get(path).header("Authorization", care)).andExpect(status().isForbidden());
        }
        for (String path : new String[]{"/api/v1/staff/support/conversations", "/api/v1/admin/reviews"}) {
            // The shared chat controller uses the servlet path to distinguish inbox from customer routes.
            mvc.perform(get(path).servletPath(path).header("Authorization", care)).andExpect(status().isOk());
        }
        mvc.perform(patch(STAFF + "/" + id + "/active").header("Authorization", admin)
                .contentType("application/json").content("{\"active\":false}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/reviews").header("Authorization", care)).andExpect(status().isUnauthorized());
    }

    @Test
    @Transactional
    void limitsEachAuthOperationBeforeCreatingAnAccountOrCheckingCredentials() throws Exception {
        String address = "192.0.2.47";
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(address.getBytes(StandardCharsets.UTF_8)));
        jdbc.update("""
                INSERT INTO auth_rate_windows(operation, client_hash, window_at, requests)
                VALUES ('login', ?, date_trunc('minute', now()), 30), ('register', ?, date_trunc('minute', now()), 8)
                """, hash, hash);
        mvc.perform(post("/api/v1/auth/login").with(request -> { request.setRemoteAddr(address); return request; })
                        .contentType("application/json").content("""
                        {"email":"production-operator@example.test","password":"OperatorFixturePassword123!"}
                        """))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("AUTH_RATE_LIMIT"));
        mvc.perform(post("/api/v1/auth/register").with(request -> { request.setRemoteAddr(address); return request; })
                        .contentType("application/json").content("""
                        {"email":"blocked-registration@example.test","fullName":"Blocked User","password":"FixturePassword123!"}
                        """))
                .andExpect(status().isTooManyRequests());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app_users WHERE email = 'blocked-registration@example.test'", Long.class)).isZero();
    }

    private String operator() throws Exception {
        return login("production-operator@example.test", "OperatorFixturePassword123!");
    }

    private String login(String email, String password) throws Exception {
        var response = mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(response).get("accessToken").asText();
    }
}
