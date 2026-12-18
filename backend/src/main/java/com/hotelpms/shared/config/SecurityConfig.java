package com.hotelpms.shared.config;

import com.hotelpms.auth.security.DatabaseJwtAuthenticationConverter;
import com.hotelpms.shared.api.ApiError;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper json,
            DatabaseJwtAuthenticationConverter converter) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> {})
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, "/api/v1/support/socket", "/api/v1/support/status").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/support/ai/message").permitAll()
                        .requestMatchers("/api/v1/support/conversations/**").hasRole("CUSTOMER")
                        .requestMatchers("/api/v1/staff/support/**").hasAnyRole("CSKH", "ADMIN")
                        .requestMatchers("/api/v1/admin/support/**", "/api/v1/admin/staff/**",
                                "/api/v1/admin/staff", "/api/v1/admin/payment-reconciliation/**",
                                "/api/v1/admin/payment-reconciliation").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/staff/dashboard").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers("/api/v1/staff/housekeeping/**", "/api/v1/staff/operations/**").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers("/api/v1/bookings/{code}/folio/**", "/api/v1/bookings/{code}/review").hasRole("CUSTOMER")
                        .requestMatchers("/api/v1/admin/service-menu/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/reviews").hasAnyRole("CSKH", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/reviews/{id}/reply",
                                "/api/v1/admin/reviews/{id}/visibility").hasAnyRole("CSKH", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/folio/{code}/{id}/release").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/rooms/{id}/reviews", "/api/v1/reviews/{id}/photos/{index}").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/payments/vnpay/ipn").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/payments/vnpay/availability", "/api/v1/payments/vnpay/status").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/payments/vnpay/checkout", "/api/v1/payments/zero").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/admin/rooms/types/{typeId}/images").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/me").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/customers/me/membership", "/api/v1/customers/me/loyalty-awards")
                            .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/customers/me/transactions", "/api/v1/customers/me/transactions/{id}")
                            .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/customers/me/vouchers", "/api/v1/customers/me/vouchers/offers")
                            .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/customers/me/vouchers/redeem", "/api/v1/bookings/{bookingCode}/voucher")
                            .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/bookings/{bookingCode}/voucher").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/rooms", "/api/v1/rooms/availability", "/api/v1/rooms/{id}", "/api/v1/rooms/{typeId}/images/{imageId}").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/payments/demo").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/payments").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/payments/attempts/{id}").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/staff/bookings/daily").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/staff/room-calendar", "/api/v1/staff/bookings/search", "/api/v1/staff/floor-overview")
                            .hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers("/api/v1/admin/rate-calendar", "/api/v1/admin/rate-calendar/**",
                                "/api/v1/admin/rate-rules", "/api/v1/admin/rate-rules/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/admin/analytics", "/api/v1/admin/analytics/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/admin/customers", "/api/v1/admin/customers/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/bookings/export.csv").hasRole("ADMIN")
                        .requestMatchers("/api/v1/staff/check-in-requests", "/api/v1/staff/check-in-requests/**")
                            .hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/staff/quick-check-in/lookup", "/api/v1/staff/quick-check-in/confirm",
                                "/api/v1/staff/stays/check-out", "/api/v1/staff/stays/delay-report")
                            .hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/staff/stays", "/api/v1/staff/stays/overdue")
                            .hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/customers/me/notification-email").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/customers/me/notification-email").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/bookings/{code}/confirmation-email").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/bookings/{code}/timeline").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/bookings/{code}/check-in-requests",
                                "/api/v1/bookings/{code}/check-in-requests/{id}/cancel").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/bookings/{bookingCode}/confirmation.pdf")
                            .hasAnyRole("CUSTOMER", "STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/pricing/quote").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/rooms/available").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/room-blocks", "/api/v1/admin/room-blocks/{id}")
                            .hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/room-blocks").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/admin/room-blocks/{id}").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/rooms/usage-history",
                                "/api/v1/admin/rooms/types", "/api/v1/admin/rooms/physical",
                                "/api/v1/admin/rooms/physical/{id}").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/rooms/types", "/api/v1/admin/rooms/physical")
                            .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/admin/rooms/types/{id}", "/api/v1/admin/rooms/physical/{id}")
                            .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/admin/rooms/types/{id}", "/api/v1/admin/rooms/physical/{id}")
                            .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/bookings").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/bookings").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/bookings/{bookingCode}")
                            .hasAnyRole("CUSTOMER", "STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/bookings/{bookingCode}/cancel",
                                "/api/v1/bookings/{bookingCode}/confirm").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/bookings/{bookingCode}/complete")
                            .hasAnyRole("STAFF", "ADMIN")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) ->
                                writeError(json, response, 401, "UNAUTHORIZED", "Cần đăng nhập hoặc token không hợp lệ"))
                        .accessDeniedHandler((request, response, exception) ->
                                writeError(json, response, 403, "FORBIDDEN", "Bạn không có quyền truy cập")))
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint((request, response, exception) ->
                                writeError(json, response, 401, "UNAUTHORIZED", "Cần đăng nhập hoặc token không hợp lệ"))
                        .accessDeniedHandler((request, response, exception) ->
                                writeError(json, response, 403, "FORBIDDEN", "Bạn không có quyền truy cập")))
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }

    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.allowed-origins}") List<String> origins) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    private void writeError(ObjectMapper json, HttpServletResponse response, int status,
            String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        if (status == 401) response.setHeader("WWW-Authenticate", "Bearer");
        json.writeValue(response.getOutputStream(), new ApiError(code, message));
    }
}
