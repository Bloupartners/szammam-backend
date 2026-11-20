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
import com.szammam.identity.service.EmailSender;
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
    protected static final String ADMIN = "/api/admin/v1";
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

    /** Replaces the logging e-mail sender so tests can capture confirmation links. */
    @MockitoBean
    protected EmailSender emailSender;

    @BeforeEach
    void resetSenders() {
        clearInvocations(otpSender, emailSender);
    }

    /** The token of the last confirmation link e-mailed to this address. */
    protected String lastEmailedToken(String to) {
        ArgumentCaptor<EmailSender.EmailMessage> message = ArgumentCaptor.forClass(EmailSender.EmailMessage.class);
        verify(emailSender, atLeastOnce()).send(message.capture());
        clearInvocations(emailSender);
        EmailSender.EmailMessage last = message.getAllValues().reversed().stream()
                .filter(candidate -> candidate.to().equals(to))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no e-mail to " + to));
        java.util.regex.Matcher token = java.util.regex.Pattern.compile("token=([A-Za-z0-9_-]+)").matcher(last.text());
        if (!token.find()) {
            throw new AssertionError("no confirmation link in: " + last.text());
        }
        return token.group(1);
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

    // ------------------------------------------------------------------ cookie surfaces (partners, landing)

    protected static final String REFRESH_COOKIE = "szammam_refresh";

    /** The refresh token from a {@code Set-Cookie: szammam_refresh=...} response header, or null. */
    protected static String refreshCookie(ResultActions result) {
        for (String header : result.andReturn().getResponse().getHeaders(HttpHeaders.SET_COOKIE)) {
            if (header.startsWith(REFRESH_COOKIE + "=")) {
                return header.substring(REFRESH_COOKIE.length() + 1, header.indexOf(';'));
            }
        }
        return null;
    }

    protected static String setCookieHeader(ResultActions result) {
        return result.andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE);
    }

    /** Header the browser apps send to the cookie endpoints (anti-CSRF: forces a CORS preflight). */
    protected static final String REQUESTED_WITH = "X-Requested-With";

    /** A request from the panel or landing page: the refresh cookie plus {@link #REQUESTED_WITH}. */
    protected static MockHttpServletRequestBuilder withRefreshCookie(MockHttpServletRequestBuilder builder,
            String token) {
        return fromBrowserApp(builder).cookie(new jakarta.servlet.http.Cookie(REFRESH_COOKIE, token));
    }

    protected static MockHttpServletRequestBuilder fromBrowserApp(MockHttpServletRequestBuilder builder) {
        return builder.header(REQUESTED_WITH, "XMLHttpRequest");
    }

    protected ResultActions partnersLoginRequest(String login, String password) throws Exception {
        return mvc.perform(json(post(PARTNERS + "/auth/login"), """
                {"login": "%s", "password": "%s"}""".formatted(login, password)));
    }

    /** Signs in to the partners panel (phone or e-mail + password) and returns the access token and cookie value. */
    protected Tokens partnersLogin(String login, String password) throws Exception {
        ResultActions result = partnersLoginRequest(login, password).andExpect(status().isOk());
        return new Tokens(read(result, "$.accessToken"), refreshCookie(result));
    }

    protected Tokens partnersLogin(TestUser user) throws Exception {
        return partnersLogin(user.phone(), PASSWORD);
    }

    protected ResultActions adminLoginRequest(String login, String password) throws Exception {
        return mvc.perform(json(post(ADMIN + "/auth/login"), """
                {"login": "%s", "password": "%s"}""".formatted(login, password)));
    }

    /** Signs in to the admin panel (ADMIN / OWNER) and returns the access token and cookie value. */
    protected Tokens adminLogin(String login, String password) throws Exception {
        ResultActions result = adminLoginRequest(login, password).andExpect(status().isOk());
        return new Tokens(read(result, "$.accessToken"), refreshCookie(result));
    }

    protected Tokens adminLogin(TestUser user) throws Exception {
        return adminLogin(user.phone(), PASSWORD);
    }

    /**
     * Creates a panel user with {@link #PASSWORD} and the given roles, and signs them in: to the admin panel when
     * the roles include ADMIN or OWNER, otherwise to the partners panel.
     */
    protected Tokens panelUser(String... roles) throws Exception {
        TestUser user = user().roles(roles).password(PASSWORD).create();
        boolean admin = java.util.Arrays.stream(roles).anyMatch(role -> role.equals("ADMIN") || role.equals("OWNER"));
        return admin ? adminLogin(user) : partnersLogin(user);
    }

    // ------------------------------------------------------------------ data helpers

    protected UserBuilder user() {
        return new UserBuilder();
    }

    protected record TestUser(UUID id, String phone, String email) {
    }

    protected record TestVendor(UUID id, TestUser owner) {
    }

    protected VendorBuilder vendor() {
        return new VendorBuilder();
    }

    /**
     * Where a vendor's sub-resources (locations, vehicles, schedules) live for one caller: the vendor's own
     * {@code /api/partners/v1/vendor} or an admin's {@code /api/admin/v1/vendors/{id}}.
     */
    protected record Panel(String base, String token) {

        public String path(String suffix) {
            return base + suffix;
        }
    }

    /** The vendor's owner, signed in to the partners panel. */
    protected Panel vendorPanel(TestVendor vendor) throws Exception {
        return new Panel(PARTNERS + "/vendor", partnersLogin(vendor.owner()).access());
    }

    /** A new ADMIN, signed in to the admin panel, acting on this vendor. */
    protected Panel adminPanel(TestVendor vendor) throws Exception {
        return new Panel(ADMIN + "/vendors/" + vendor.id(), panelUser("ADMIN").access());
    }

    /** Inserts a food type with a unique code (tests share one database) and returns the code. */
    protected String foodType(boolean active) {
        String code = "ft_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        jdbc.update("INSERT INTO food_types (code, name_en, name_pl, sort_order, is_active) VALUES (?, ?, ?, 5, ?)",
                code, "EN " + code, "PL " + code, active);
        return code;
    }

    /** Inserts a vendor (and, unless given, its VENDOR account with {@link #PASSWORD}) straight into the database. */
    protected final class VendorBuilder {

        private TestUser owner;
        private String name = "Test Vendor";
        private String status = "pending_review";
        private String taxId;
        private final List<String> foodTypes = new ArrayList<>();

        public VendorBuilder owner(TestUser value) {
            owner = value;
            return this;
        }

        public VendorBuilder name(String value) {
            name = value;
            return this;
        }

        /** Database value: pending_review, active, paused, suspended, closed. */
        public VendorBuilder status(String value) {
            status = value;
            return this;
        }

        public VendorBuilder taxId(String value) {
            taxId = value;
            return this;
        }

        public VendorBuilder foodTypes(String... codes) {
            foodTypes.addAll(List.of(codes));
            return this;
        }

        public TestVendor create() {
            TestUser account = owner != null ? owner : user().roles("VENDOR").password(PASSWORD).create();
            UUID id = jdbc.queryForObject("""
                    INSERT INTO vendors (user_id, name, tax_id, contact_phone, contact_email, status, commission_rate,
                                         approved_at)
                    VALUES (?, ?, ?, ?, ?, ?::vendor_status, 10.00, CASE WHEN ? <> 'pending_review' THEN now() END)
                    RETURNING id""", UUID.class,
                    account.id(), name, taxId, account.phone(), account.email(), status, status);
            for (String code : foodTypes) {
                jdbc.update("INSERT INTO vendor_food_types (vendor_id, food_type_id) SELECT ?, id FROM food_types WHERE code = ?",
                        id, code);
            }
            return new TestVendor(id, account);
        }
    }

    /** A random but format-valid Polish NIP (10 digits). */
    protected static String taxId() {
        return String.format("%010d", java.util.concurrent.ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L));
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
}
