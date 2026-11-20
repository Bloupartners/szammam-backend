package com.szammam.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;
import com.szammam.identity.domain.OtpPurpose;

/** Couriers (docs/access-matrix.md, "Couriers"): vendors add them with SMS-code consent, admins directly. */
class CouriersApiTest extends AbstractApiTest {

    private static final String COURIERS = PARTNERS + "/vendor/couriers";

    private ResultActions invite(Tokens vendor, String phone) throws Exception {
        return mvc.perform(bearer(json(post(COURIERS + "/invite"), """
                {"phoneNumber": "%s"}""".formatted(phone)), vendor.access()));
    }

    private ResultActions confirm(Tokens vendor, String body) throws Exception {
        return mvc.perform(bearer(json(post(COURIERS), body), vendor.access()));
    }

    private String inviteCode(Tokens vendor, String phone) throws Exception {
        invite(vendor, phone).andExpect(status().isAccepted());
        return lastOtp(phone, OtpPurpose.PHONE_VERIFICATION);
    }

    private String vehicle(Tokens vendor) throws Exception {
        return read(mvc.perform(bearer(json(post(PARTNERS + "/vendor/vehicles"), """
                {"type": "BIKE", "name": "Bike"}"""), vendor.access())).andExpect(status().isCreated()), "$.id");
    }

    /** Puts a courier straight into the database; returns its id. */
    private UUID courierOf(TestVendor vendor, TestUser user) {
        jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE code = 'COURIER' ON CONFLICT DO NOTHING",
                user.id());
        return jdbc.queryForObject("INSERT INTO couriers (user_id, vendor_id) VALUES (?, ?) RETURNING id", UUID.class,
                user.id(), vendor.id());
    }

    // ------------------------------------------------------------------ vendor: adding a courier

    @Test
    void aVendorAddsANewCourierWithTheCodeThePhoneReceived() throws Exception {
        TestVendor owner = vendor().status("active").create();
        Tokens vendor = partnersLogin(owner.owner());
        String bike = vehicle(vendor);
        String phone = TestData.phone();

        invite(vendor, phone)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());
        String code = lastOtp(phone, OtpPurpose.PHONE_VERIFICATION);

        String id = read(confirm(vendor, """
                {"phoneNumber": "%s", "code": "%s", "fullName": "Kamil Kurier", "vehicleId": "%s"}"""
                .formatted(phone, code, bike))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.fullName").value("Kamil Kurier"))
                .andExpect(jsonPath("$.phoneNumber").value(phone))
                .andExpect(jsonPath("$.vehicleId").value(bike))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.vendorId").doesNotExist())
                .andExpect(jsonPath("$.updatedAt").doesNotExist()), "$.id");

        assertThat(jdbc.queryForObject("""
                SELECT u.status::text || ':' || (u.phone_verified_at IS NOT NULL) || ':' || string_agg(r.code, ',')
                FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN roles r ON r.id = ur.role_id
                WHERE u.phone_number = ? GROUP BY u.status, u.phone_verified_at""", String.class, phone))
                .isEqualTo("active:true:COURIER");
        mvc.perform(bearer(get(COURIERS), vendor.access())).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(bearer(get(COURIERS + "/" + id), vendor.access())).andExpect(status().isOk());
        // the code is spent
        confirm(vendor, """
                {"phoneNumber": "%s", "code": "%s", "fullName": "Again"}""".formatted(phone, code))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("otp_invalid"));
    }

    @Test
    void anExistingAccountIsLinkedOnlyAfterItsOwnerGaveTheCodeAndKeepsItsName() throws Exception {
        Tokens vendor = partnersLogin(vendor().create().owner());
        TestUser customer = user().name("Celina Klientka").create();
        String unknown = TestData.phone();

        // the vendor cannot tell whether a number is registered: both answers are the same
        String a = invite(vendor, customer.phone()).andExpect(status().isAccepted()).andReturn().getResponse()
                .getContentAsString().replaceAll("\"expiresAt\":\"[^\"]+\"", "");
        String b = invite(vendor, unknown).andExpect(status().isAccepted()).andReturn().getResponse()
                .getContentAsString().replaceAll("\"expiresAt\":\"[^\"]+\"", "");
        assertThat(a).isEqualTo(b);

        String code = lastOtp(customer.phone(), OtpPurpose.PHONE_VERIFICATION);
        confirm(vendor, """
                {"phoneNumber": "%s", "code": "%s", "fullName": "Somebody Else"}""".formatted(customer.phone(), code))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fullName").value("Celina Klientka"));
        assertThat(jdbc.queryForList("""
                SELECT r.code FROM user_roles ur JOIN roles r ON r.id = ur.role_id WHERE ur.user_id = ? ORDER BY r.id""",
                String.class, customer.id())).containsExactly("COURIER", "CUSTOMER");
    }

    @Test
    void aWrongCodeOrAMissingNameChangesNothing() throws Exception {
        Tokens vendor = partnersLogin(vendor().create().owner());
        String phone = TestData.phone();
        String code = inviteCode(vendor, phone);

        confirm(vendor, """
                {"phoneNumber": "%s", "code": "000000", "fullName": "X"}""".formatted(phone))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("otp_invalid"));
        confirm(vendor, """
                {"phoneNumber": "%s", "code": "%s"}""".formatted(phone, code))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("full_name_required"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE phone_number = ?", Integer.class, phone)).isZero();
        // the same code still works once the name is there
        confirm(vendor, """
                {"phoneNumber": "%s", "code": "%s", "fullName": "Nowy Kurier"}""".formatted(phone, code))
                .andExpect(status().isCreated());
    }

    @Test
    void aCodeOnlyWorksForTheVendorWhoAskedForIt() throws Exception {
        Tokens first = partnersLogin(vendor().create().owner());
        Tokens second = partnersLogin(vendor().create().owner());
        String phone = TestData.phone();
        String code = inviteCode(first, phone);
        confirm(second, """
                {"phoneNumber": "%s", "code": "%s", "fullName": "X"}""".formatted(phone, code))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("otp_invalid"));
    }

    @Test
    void someoneWhoIsAlreadyACourierIsReportedOnlyAfterACorrectCode() throws Exception {
        TestUser taken = user().roles("COURIER").create();
        courierOf(vendor().create(), taken);
        Tokens vendor = partnersLogin(vendor().create().owner());

        String code = inviteCode(vendor, taken.phone());
        confirm(vendor, """
                {"phoneNumber": "%s", "code": "%s", "fullName": "X"}""".formatted(taken.phone(), code))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("courier_exists"));
    }

    @Test
    void aBlockedAccountCannotBecomeACourier() throws Exception {
        Tokens vendor = partnersLogin(vendor().create().owner());
        TestUser blocked = user().status("blocked").create();
        String code = inviteCode(vendor, blocked.phone());
        confirm(vendor, """
                {"phoneNumber": "%s", "code": "%s"}""".formatted(blocked.phone(), code))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("user_blocked"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM couriers WHERE user_id = ?", Integer.class, blocked.id()))
                .isZero();
    }

    @Test
    void invitesFollowTheSmsLimitsAndValidation() throws Exception {
        Tokens vendor = partnersLogin(vendor().create().owner());
        String phone = TestData.phone();
        invite(vendor, phone).andExpect(status().isAccepted());
        invite(vendor, phone)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("otp_cooldown"))
                .andExpect(header().exists("Retry-After"));
        clock.advance(Duration.ofSeconds(61));
        invite(vendor, phone).andExpect(status().isAccepted());
        invite(vendor, "12")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_phone"));
        confirm(vendor, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.phoneNumber").isNotEmpty())
                .andExpect(jsonPath("$.errors.code").isNotEmpty());
    }

    @Test
    void theVehicleMustBeTheVendorsOwnAndActive() throws Exception {
        Tokens vendor = partnersLogin(vendor().create().owner());
        Tokens other = partnersLogin(vendor().create().owner());
        String foreign = vehicle(other);
        String phone = TestData.phone();
        String code = inviteCode(vendor, phone);
        confirm(vendor, """
                {"phoneNumber": "%s", "code": "%s", "fullName": "X", "vehicleId": "%s"}""".formatted(phone, code, foreign))
                .andExpect(status().isNotFound());

        String own = vehicle(vendor);
        mvc.perform(bearer(json(patch(PARTNERS + "/vendor/vehicles/" + own), "{\"active\": false}"), vendor.access()));
        confirm(vendor, """
                {"phoneNumber": "%s", "code": "%s", "fullName": "X", "vehicleId": "%s"}""".formatted(phone, code, own))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("vehicle_inactive"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE phone_number = ?", Integer.class, phone)).isZero();
    }

    // ------------------------------------------------------------------ vendor: managing couriers

    @Test
    void aVendorManagesOwnCouriersOnly() throws Exception {
        TestVendor owner = vendor().create();
        Tokens vendor = partnersLogin(owner.owner());
        TestUser courierUser = user().name("Kurier Jeden").roles("COURIER").create();
        UUID courier = courierOf(owner, courierUser);
        UUID foreign = courierOf(vendor().create(), user().roles("COURIER").create());
        String bike = vehicle(vendor);

        mvc.perform(bearer(get(COURIERS), vendor.access()))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].fullName").value("Kurier Jeden"));
        mvc.perform(bearer(get(COURIERS + "/" + foreign), vendor.access())).andExpect(status().isNotFound());
        mvc.perform(bearer(json(patch(COURIERS + "/" + foreign), "{\"available\": true}"), vendor.access()))
                .andExpect(status().isNotFound());

        mvc.perform(bearer(json(patch(COURIERS + "/" + courier), """
                {"vehicleId": "%s", "available": true}""".formatted(bike)), vendor.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicleId").value(bike))
                .andExpect(jsonPath("$.available").value(true));
        mvc.perform(bearer(json(patch(COURIERS + "/" + courier), """
                {"vehicleId": "", "status": "INACTIVE"}"""), vendor.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicleId").doesNotExist())
                .andExpect(jsonPath("$.status").value("INACTIVE"));
        mvc.perform(bearer(json(patch(COURIERS + "/" + courier), "{\"fullName\": \"X\"}"), vendor.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("malformed_request"));

        mvc.perform(bearer(delete(COURIERS + "/" + courier), vendor.access())).andExpect(status().isNoContent());
        mvc.perform(bearer(get(COURIERS), vendor.access())).andExpect(jsonPath("$", hasSize(0)));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM user_roles ur JOIN roles r ON r.id = ur.role_id WHERE ur.user_id = ? AND r.code = 'COURIER'""",
                Integer.class, courierUser.id())).isZero();
        // a removed courier can be added again
        String code = inviteCode(vendor, courierUser.phone());
        confirm(vendor, """
                {"phoneNumber": "%s", "code": "%s"}""".formatted(courierUser.phone(), code))
                .andExpect(status().isCreated());
    }

    @Test
    void aClosedVendorReadsButChangesNoCouriers() throws Exception {
        TestVendor closed = vendor().status("closed").create();
        UUID courier = courierOf(closed, user().roles("COURIER").create());
        Tokens vendor = partnersLogin(closed.owner());
        mvc.perform(bearer(get(COURIERS), vendor.access())).andExpect(jsonPath("$", hasSize(1)));
        invite(vendor, TestData.phone()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("vendor_closed"));
        mvc.perform(bearer(json(patch(COURIERS + "/" + courier), "{\"available\": true}"), vendor.access()))
                .andExpect(status().isConflict());
        mvc.perform(bearer(delete(COURIERS + "/" + courier), vendor.access())).andExpect(status().isConflict());
        verify(otpSender, never()).send(anyString(), anyString(), any());
    }

    @Test
    void aVendorAccountWithoutABusinessHasNoCouriers() throws Exception {
        Tokens vendor = panelUser("VENDOR");
        mvc.perform(bearer(get(COURIERS), vendor.access()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("no_vendor"));
    }

    // ------------------------------------------------------------------ ADMIN

    @Test
    void adminAddsCouriersForAnyVendorWithoutACode() throws Exception {
        TestVendor owner = vendor().create();
        Tokens admin = panelUser("ADMIN");
        TestUser existing = user().name("Istniejący").create();

        mvc.perform(bearer(json(post(ADMIN + "/vendors/" + owner.id() + "/couriers"), """
                {"userId": "%s"}""".formatted(existing.id())), admin.access()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(existing.id().toString()))
                .andExpect(jsonPath("$.vendorId").value(owner.id().toString()))
                .andExpect(jsonPath("$.fullName").value("Istniejący"))
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());
        String phone = TestData.phone();
        mvc.perform(bearer(json(post(ADMIN + "/vendors/" + owner.id() + "/couriers"), """
                {"account": {"fullName": "Nowy", "phoneNumber": "%s"}}""".formatted(phone)), admin.access()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phoneNumber").value(phone));

        mvc.perform(bearer(json(post(ADMIN + "/vendors/" + owner.id() + "/couriers"), """
                {"userId": "%s"}""".formatted(existing.id())), admin.access()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("courier_exists"));
        mvc.perform(bearer(json(post(ADMIN + "/vendors/" + owner.id() + "/couriers"), "{}"), admin.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("account_required"));
        TestUser blocked = user().status("blocked").create();
        mvc.perform(bearer(json(post(ADMIN + "/vendors/" + owner.id() + "/couriers"), """
                {"userId": "%s"}""".formatted(blocked.id())), admin.access()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("account_not_active"));
        mvc.perform(bearer(json(post(ADMIN + "/vendors/" + UUID.randomUUID() + "/couriers"), """
                {"userId": "%s"}""".formatted(existing.id())), admin.access()))
                .andExpect(status().isNotFound());
        mvc.perform(bearer(get(ADMIN + "/vendors/" + owner.id() + "/couriers"), admin.access()))
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void adminListsFiltersAndManagesEveryCourier() throws Exception {
        String marker = "Q" + UUID.randomUUID().toString().substring(0, 6);
        TestVendor first = vendor().create();
        TestVendor second = vendor().create();
        UUID one = courierOf(first, user().name(marker + " One").roles("COURIER").create());
        UUID two = courierOf(second, user().name(marker + " Two").roles("COURIER").create());
        jdbc.update("UPDATE couriers SET is_available = true WHERE id = ?", two);
        Tokens admin = panelUser("ADMIN");

        mvc.perform(bearer(get(ADMIN + "/couriers").param("q", marker.toLowerCase()), admin.access()))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].fullName", containsInAnyOrder(marker + " One", marker + " Two")));
        mvc.perform(bearer(get(ADMIN + "/couriers").param("vendorId", first.id().toString()), admin.access()))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(one.toString()));
        mvc.perform(bearer(get(ADMIN + "/couriers").param("q", marker).param("available", "true"), admin.access()))
                .andExpect(jsonPath("$.content[0].id").value(two.toString()));
        mvc.perform(bearer(get(ADMIN + "/couriers").param("q", marker).param("status", "INACTIVE"), admin.access()))
                .andExpect(jsonPath("$.totalElements").value(0));

        mvc.perform(bearer(json(patch(ADMIN + "/couriers/" + one), "{\"status\": \"INACTIVE\"}"), admin.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));
        mvc.perform(bearer(get(ADMIN + "/couriers/" + one), admin.access())).andExpect(jsonPath("$.status").value("INACTIVE"));
        mvc.perform(bearer(get(ADMIN + "/audit-logs").param("entityType", "couriers").param("entityId", one.toString()),
                admin.access())).andExpect(jsonPath("$.content[0].action").value("update"));
        mvc.perform(bearer(delete(ADMIN + "/couriers/" + one), admin.access())).andExpect(status().isNoContent());
        mvc.perform(bearer(get(ADMIN + "/couriers/" + one), admin.access())).andExpect(status().isNotFound());

        Tokens vendor = panelUser("VENDOR");
        mvc.perform(bearer(get(ADMIN + "/couriers"), vendor.access())).andExpect(status().isUnauthorized());
    }
}
