package com.szammam;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.service.OtpSender;

/**
 * Full application (security + web + services + szammam-db schema on PostgreSQL in Testcontainers) driven over
 * HTTP with MockMvc. All API tests share this configuration, so they share one Spring context and one database.
 * Every test creates its own users with random phone numbers, so tests never depend on each other's data.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, TestClockConfiguration.class })
public abstract class AbstractApiTest {

    protected static final String MOBILE = "/api/mobile/v1";
    protected static final String PARTNERS = "/api/partners/v1";
    protected static final String LANDING = "/api/landing/v1";
    protected static final String PASSWORD = "correct-horse-battery";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected MutableClock clock;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    /** Replaces the logging SMS sender so tests can capture the generated code. */
    @MockitoBean
    protected OtpSender otpSender;

    @BeforeEach
    void resetSenders() {
        clearInvocations(otpSender);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    // ------------------------------------------------------------------ HTTP helpers

    protected static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
        return builder.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    protected static MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder builder, String accessToken) {
        return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }

    protected static String read(ResultActions result, String path) throws Exception {
        Object value = JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
        return value == null ? null : value.toString();
    }

    // ------------------------------------------------------------------ OTP helpers

    /** The last code the (mocked) SMS sender received for this phone and purpose. */
    protected String lastOtp(String phone, OtpPurpose purpose) {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(otpSender, atLeastOnce()).send(eq(phone), code.capture(), eq(purpose));
        clearInvocations(otpSender);
        return code.getValue();
    }

    protected String requestLoginOtp(String surface, String phone) throws Exception {
        mvc.perform(json(post(surface + "/auth/otp/request"), """
                {"phoneNumber": "%s"}""".formatted(phone)))
                .andExpect(status().isAccepted());
        return lastOtp(phone, OtpPurpose.LOGIN);
    }

    /** Signs in (or signs up) on the mobile API and returns the token pair. */
    protected Tokens mobileSignIn(String phone) throws Exception {
        String code = requestLoginOtp(MOBILE, phone);
        ResultActions result = mvc.perform(json(post(MOBILE + "/auth/otp/verify"), """
                {"phoneNumber": "%s", "code": "%s", "fullName": "Mobile User"}""".formatted(phone, code)))
                .andExpect(status().isOk());
        return new Tokens(read(result, "$.accessToken"), read(result, "$.refreshToken"));
    }

    protected Tokens mobileSignIn(TestUser user) throws Exception {
        return mobileSignIn(user.phone());
    }

    protected record Tokens(String access, String refresh) {
    }

    // ------------------------------------------------------------------ data helpers

    protected UserBuilder user() {
        return new UserBuilder();
    }

    protected record TestUser(UUID id, String phone, String email) {
    }

    /** Inserts a user straight into the database, the way szammam-db's seed would. */
    protected final class UserBuilder {

        private String fullName = "Test User";
        private String phone = TestData.phone();
        private String email = TestData.email();
        private String status = "active";
        private String password;
        private boolean phoneVerified = true;
        private final List<String> roles = new ArrayList<>();

        public UserBuilder name(String value) {
            fullName = value;
            return this;
        }

        public UserBuilder phone(String value) {
            phone = value;
            return this;
        }

        public UserBuilder email(String value) {
            email = value;
            return this;
        }

        public UserBuilder status(String value) {
            status = value;
            phoneVerified = !"pending".equals(value);
            return this;
        }

        public UserBuilder password(String value) {
            password = value;
            return this;
        }

        public UserBuilder roles(String... codes) {
            roles.addAll(List.of(codes));
            return this;
        }

        public TestUser create() {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO users (full_name, phone_number, email, status, password_hash, phone_verified_at)
                    VALUES (?, ?, ?, ?, ?, CASE WHEN ? THEN now() END) RETURNING id""", UUID.class,
                    fullName, phone, email, status, password == null ? null : passwordEncoder.encode(password),
                    phoneVerified);
            for (String role : roles.isEmpty() ? List.of("CUSTOMER") : roles) {
                jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE code = ?", id, role);
            }
            return new TestUser(id, phone, email);
        }
    }

    // ------------------------------------------------------------------ legacy /api/v1 helper (removed with it)

    protected String createUser(String phone) throws Exception {
        ResultActions result = mvc.perform(json(post("/api/v1/users"), """
                {"fullName": "Test User", "phoneNumber": "%s"}""".formatted(phone)))
                .andExpect(status().isCreated());
        return read(result, "$.id");
    }
}
