package com.szammam.api.partners;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;

/** Partners panel: the "Partners · ADMIN (any user)" column, plus the OWNER-only rules. */
class PartnersAdminUsersApiTest extends AbstractApiTest {

    private ResultActions as(Tokens tokens, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(bearer(request, tokens.access()));
    }

    private ResultActions patchUser(Tokens actor, UUID id, String body) throws Exception {
        return as(actor, json(patch(PARTNERS + "/users/" + id), body));
    }

    // ------------------------------------------------------------------ read

    @Test
    void adminSeesEveryFieldOfAnyUser() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser customer = user().name("Celina").create();

        as(admin, get(PARTNERS + "/users/" + customer.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(customer.id().toString()))
                .andExpect(jsonPath("$.fullName").value("Celina"))
                .andExpect(jsonPath("$.phoneNumber").value(customer.phone()))
                .andExpect(jsonPath("$.email").value(customer.email()))
                .andExpect(jsonPath("$.phoneVerifiedAt").isNotEmpty())
                .andExpect(jsonPath("$.phoneVerified").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.locale").value("pl"))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.lastLoginAt").isEmpty())
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andExpect(jsonPath("$.deletedAt").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void unknownUserIsNotFound() throws Exception {
        Tokens admin = panelUser("ADMIN");
        as(admin, get(PARTNERS + "/users/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("not_found"));
    }

    @Test
    void listSearchesFiltersAndPages() throws Exception {
        Tokens admin = panelUser("ADMIN");
        String marker = "Zx" + UUID.randomUUID().toString().substring(0, 8);
        TestUser vendor = user().name(marker + " Vendor").roles("VENDOR").create();
        user().name(marker + " Blocked").status("blocked").create();
        user().name(marker + " Customer").create();

        as(admin, get(PARTNERS + "/users").param("q", marker.toLowerCase()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[*].fullName", everyItem(containsString(marker))));
        as(admin, get(PARTNERS + "/users").param("q", marker).param("status", "BLOCKED"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].status").value("BLOCKED"));
        as(admin, get(PARTNERS + "/users").param("q", marker).param("role", "VENDOR"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(vendor.id().toString()));
        as(admin, get(PARTNERS + "/users").param("q", vendor.email().toUpperCase()))
                .andExpect(jsonPath("$.totalElements").value(1));
        as(admin, get(PARTNERS + "/users").param("q", vendor.phone().substring(3)))
                .andExpect(jsonPath("$.totalElements").value(1));
        as(admin, get(PARTNERS + "/users").param("q", marker).param("size", "2").param("page", "1"))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        as(admin, get(PARTNERS + "/users").param("size", "1000"))
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void listRejectsUnknownFilterValues() throws Exception {
        Tokens admin = panelUser("ADMIN");
        as(admin, get(PARTNERS + "/users").param("status", "DELETED")).andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ create

    @Test
    void adminCreatesAVendorAccountThatCanSignIn() throws Exception {
        Tokens admin = panelUser("ADMIN");
        String phone = TestData.phone();
        String email = TestData.email();

        ResultActions created = as(admin, json(post(PARTNERS + "/users"), """
                {"fullName": "Nowy Vendor", "phoneNumber": "%s", "email": "%s", "password": "vendor-password-1",
                 "roles": ["VENDOR", "CUSTOMER"]}""".formatted(phone, email)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/partners/v1/users/")))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.phoneVerified").value(false))
                .andExpect(jsonPath("$.roles[0]").value("VENDOR"))
                .andExpect(jsonPath("$.roles[1]").value("CUSTOMER"));

        partnersLoginRequest(email, "vendor-password-1").andExpect(status().isOk());
        as(admin, get(PARTNERS + "/audit-logs").param("entityId", read(created, "$.id")).param("action", "create"))
                .andExpect(jsonPath("$.content[0].newValues.fullName").value("Nowy Vendor"))
                .andExpect(jsonPath("$.content[0].newValues.passwordHash").doesNotExist());
    }

    @Test
    void createDefaultsToAnActiveCustomer() throws Exception {
        Tokens admin = panelUser("ADMIN");
        as(admin, json(post(PARTNERS + "/users"), """
                {"fullName": "Klient", "phoneNumber": "%s"}""".formatted(TestData.phone())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roles", hasSize(1)))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void createRejectsDuplicatesAndInvalidValues() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser existing = user().create();
        as(admin, json(post(PARTNERS + "/users"), """
                {"fullName": "X", "phoneNumber": "%s"}""".formatted(existing.phone())))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("phone_taken"));
        as(admin, json(post(PARTNERS + "/users"), """
                {"fullName": "X", "phoneNumber": "%s", "email": "%s"}""".formatted(TestData.phone(),
                existing.email().toUpperCase())))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("email_taken"));
        as(admin, json(post(PARTNERS + "/users"), """
                {"fullName": "X", "phoneNumber": "12"}"""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid_phone"));
        as(admin, json(post(PARTNERS + "/users"), """
                {"fullName": "X", "phoneNumber": "%s", "password": "short"}""".formatted(TestData.phone())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("weak_password"));
        as(admin, json(post(PARTNERS + "/users"), """
                {"fullName": "X", "phoneNumber": "%s", "email": "not-an-email"}""".formatted(TestData.phone())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.email").isNotEmpty());
        as(admin, json(post(PARTNERS + "/users"), """
                {"fullName": "X", "phoneNumber": "%s", "roles": ["PILOT"]}""".formatted(TestData.phone())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("unknown_role"));
        as(admin, json(post(PARTNERS + "/users"), "{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.fullName").isNotEmpty());
    }

    @Test
    void onlyTheOwnerCreatesAdminsAndNobodyCreatesOwners() throws Exception {
        Tokens admin = panelUser("ADMIN");
        Tokens owner = panelUser("OWNER");
        String body = """
                {"fullName": "Admin 2", "phoneNumber": "%s", "password": "admin-password-1", "roles": ["ADMIN"]}""";

        as(admin, json(post(PARTNERS + "/users"), body.formatted(TestData.phone())))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("owner_required"));
        as(owner, json(post(PARTNERS + "/users"), body.formatted(TestData.phone())))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.roles[0]").value("ADMIN"));
        as(owner, json(post(PARTNERS + "/users"), """
                {"fullName": "O2", "phoneNumber": "%s", "roles": ["OWNER"]}""".formatted(TestData.phone())))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("role_not_grantable"));
    }

    // ------------------------------------------------------------------ update

    @Test
    void adminChangesEveryWritableFieldOfAUser() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser user = user().create();
        String phone = TestData.phone();
        String email = TestData.email();

        patchUser(admin, user.id(), """
                {"fullName": "Zmienione", "phoneNumber": "%s", "email": "%s", "locale": "en", "status": "PENDING"}"""
                .formatted(phone, email))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Zmienione"))
                .andExpect(jsonPath("$.phoneNumber").value(phone))
                .andExpect(jsonPath("$.phoneVerified").value(false))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.locale").value("en"))
                .andExpect(jsonPath("$.status").value("PENDING"));

        patchUser(admin, user.id(), """
                {"email": ""}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").isEmpty());
    }

    @Test
    void updateRejectsTakenPhoneAndEmailAndReadOnlyFields() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser user = user().create();
        TestUser other = user().create();
        patchUser(admin, user.id(), "{\"phoneNumber\": \"%s\"}".formatted(other.phone()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("phone_taken"));
        patchUser(admin, user.id(), "{\"email\": \"%s\"}".formatted(other.email()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("email_taken"));
        for (String readOnly : new String[] { "{\"id\": null}", "{\"createdAt\": null}", "{\"lastLoginAt\": null}",
                "{\"updatedAt\": null}", "{\"phoneVerifiedAt\": null}", "{\"roles\": []}" }) {
            patchUser(admin, user.id(), readOnly).andExpect(status().isBadRequest());
        }
        patchUser(admin, UUID.randomUUID(), "{\"locale\": \"en\"}").andExpect(status().isNotFound());
    }

    @Test
    void blockingAUserEndsTheirSessionsAtOnce() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens vendorTokens = partnersLogin(vendor);

        patchUser(admin, vendor.id(), "{\"status\": \"BLOCKED\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("BLOCKED"));

        mvc.perform(bearer(get(PARTNERS + "/users/me"), vendorTokens.access())).andExpect(status().isUnauthorized());
        mvc.perform(withRefreshCookie(post(PARTNERS + "/auth/refresh"), vendorTokens.refresh()))
                .andExpect(status().isUnauthorized());
        partnersLoginRequest(vendor.phone(), PASSWORD).andExpect(status().isForbidden());
    }

    @Test
    void adminCannotChangeOwnStatusThroughTheUserEndpoint() throws Exception {
        TestUser adminUser = user().roles("ADMIN").password(PASSWORD).create();
        Tokens admin = partnersLogin(adminUser);
        patchUser(admin, adminUser.id(), "{\"status\": \"BLOCKED\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("cannot_change_own_account"));
        patchUser(admin, adminUser.id(), "{\"locale\": \"en\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.locale").value("en"));
    }

    // ------------------------------------------------------------------ delete

    @Test
    void adminSoftDeletesAUser() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser user = user().create();
        Tokens userTokens = mobileSignIn(user);

        as(admin, delete(PARTNERS + "/users/" + user.id())).andExpect(status().isNoContent());
        as(admin, get(PARTNERS + "/users/" + user.id())).andExpect(status().isNotFound());
        mvc.perform(bearer(get(MOBILE + "/me"), userTokens.access())).andExpect(status().isUnauthorized());
        as(admin, delete(PARTNERS + "/users/" + user.id())).andExpect(status().isNotFound());
    }

    @Test
    void nobodyDeletesThemselvesOrTheOwnerHere() throws Exception {
        TestUser adminUser = user().roles("ADMIN").password(PASSWORD).create();
        Tokens admin = partnersLogin(adminUser);
        TestUser ownerUser = user().roles("OWNER").password(PASSWORD).create();
        Tokens owner = partnersLogin(ownerUser);

        as(admin, delete(PARTNERS + "/users/" + adminUser.id()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("cannot_change_own_account"));
        as(admin, delete(PARTNERS + "/users/" + ownerUser.id()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("owner_protected"));
        as(owner, delete(PARTNERS + "/users/" + ownerUser.id()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("cannot_change_own_account"));
        as(owner, delete(PARTNERS + "/users/" + adminUser.id())).andExpect(status().isNoContent());
    }

    // ------------------------------------------------------------------ password

    @Test
    void adminSetsAPasswordAndTheUsersSessionsEnd() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens vendorTokens = partnersLogin(vendor);

        as(admin, json(put(PARTNERS + "/users/" + vendor.id() + "/password"), """
                {"password": "short"}"""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("weak_password"));
        as(admin, json(put(PARTNERS + "/users/" + vendor.id() + "/password"), """
                {"password": "reset-by-admin-1"}"""))
                .andExpect(status().isNoContent());

        partnersLoginRequest(vendor.phone(), "reset-by-admin-1").andExpect(status().isOk());
        mvc.perform(withRefreshCookie(post(PARTNERS + "/auth/refresh"), vendorTokens.refresh()))
                .andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ roles

    @Test
    void adminGrantsAndRevokesNonAdminRoles() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser user = user().create();

        as(admin, json(post(PARTNERS + "/users/" + user.id() + "/roles"), "{\"role\": \"VENDOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", hasItem("VENDOR")));
        as(admin, json(post(PARTNERS + "/users/" + user.id() + "/roles"), "{\"role\": \"VENDOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", hasSize(2)));
        as(admin, delete(PARTNERS + "/users/" + user.id() + "/roles/CUSTOMER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", hasSize(1)))
                .andExpect(jsonPath("$.roles[0]").value("VENDOR"));
        as(admin, delete(PARTNERS + "/users/" + user.id() + "/roles/CUSTOMER"))
                .andExpect(status().isNotFound());
        as(admin, json(post(PARTNERS + "/users/" + user.id() + "/roles"), "{\"role\": \"PILOT\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("unknown_role"));
        as(admin, json(post(PARTNERS + "/users/" + user.id() + "/roles"), "{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminRoleIsManagedOnlyByTheOwnerAndOwnerRoleByNobody() throws Exception {
        Tokens admin = panelUser("ADMIN");
        Tokens owner = panelUser("OWNER");
        TestUser user = user().create();
        TestUser otherAdmin = user().roles("ADMIN").create();

        as(admin, json(post(PARTNERS + "/users/" + user.id() + "/roles"), "{\"role\": \"ADMIN\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("owner_required"));
        as(admin, delete(PARTNERS + "/users/" + otherAdmin.id() + "/roles/ADMIN"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("owner_required"));
        as(owner, json(post(PARTNERS + "/users/" + user.id() + "/roles"), "{\"role\": \"ADMIN\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.roles", hasItem("ADMIN")));
        as(owner, delete(PARTNERS + "/users/" + otherAdmin.id() + "/roles/ADMIN")).andExpect(status().isOk());
        as(owner, json(post(PARTNERS + "/users/" + user.id() + "/roles"), "{\"role\": \"OWNER\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("role_not_grantable"));
    }

    @Test
    void nobodyChangesTheirOwnRoles() throws Exception {
        TestUser ownerUser = user().roles("OWNER").password(PASSWORD).create();
        Tokens owner = partnersLogin(ownerUser);
        as(owner, json(post(PARTNERS + "/users/" + ownerUser.id() + "/roles"), "{\"role\": \"VENDOR\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("cannot_change_own_account"));
        as(owner, delete(PARTNERS + "/users/" + ownerUser.id() + "/roles/OWNER"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("cannot_change_own_account"));
    }

    @Test
    void theOwnerAccountIsProtectedFromAdmins() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser ownerUser = user().roles("OWNER").password(PASSWORD).create();

        patchUser(admin, ownerUser.id(), "{\"status\": \"BLOCKED\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("owner_protected"));
        as(admin, json(put(PARTNERS + "/users/" + ownerUser.id() + "/password"), """
                {"password": "taken-over-pass"}"""))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("owner_protected"));
        as(admin, json(post(PARTNERS + "/users/" + ownerUser.id() + "/roles"), "{\"role\": \"VENDOR\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("owner_protected"));
        as(admin, get(PARTNERS + "/users/" + ownerUser.id())).andExpect(status().isOk());
    }

    @Test
    void ownerManagesAdmins() throws Exception {
        Tokens owner = panelUser("OWNER");
        TestUser adminUser = user().roles("ADMIN").password(PASSWORD).create();
        patchUser(owner, adminUser.id(), "{\"status\": \"BLOCKED\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("BLOCKED"));
    }

    @Test
    void rolesDictionaryIsListed() throws Exception {
        Tokens admin = panelUser("ADMIN");
        as(admin, get(PARTNERS + "/roles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", org.hamcrest.Matchers.contains("ADMIN", "VENDOR", "COURIER",
                        "CUSTOMER", "OWNER")))
                .andExpect(jsonPath("$[0].name").value("Administrator"));
    }

    // ------------------------------------------------------------------ devices and sessions of any user

    @Test
    void adminSeesDevicesWithoutPushTokens() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser user = user().create();
        Tokens userTokens = mobileSignIn(user);
        mvc.perform(bearer(json(post(MOBILE + "/devices"), """
                {"platform": "IOS", "pushToken": "secret-push-%s", "appVersion": "2.0"}""".formatted(UUID.randomUUID())),
                userTokens.access())).andExpect(status().isCreated());

        as(admin, get(PARTNERS + "/users/" + user.id() + "/devices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].platform").value("IOS"))
                .andExpect(jsonPath("$[0].appVersion").value("2.0"))
                .andExpect(jsonPath("$[0].lastSeenAt").isNotEmpty())
                .andExpect(jsonPath("$[0].createdAt").isNotEmpty())
                .andExpect(jsonPath("$[0].pushToken").doesNotExist());
        as(admin, get(PARTNERS + "/users/" + UUID.randomUUID() + "/devices")).andExpect(status().isNotFound());
    }

    @Test
    void adminListsAndEndsSessionsOfAnyUser() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser user = user().create();
        Tokens userTokens = mobileSignIn(user);

        String sessionId = read(as(admin, get(PARTNERS + "/users/" + user.id() + "/sessions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].clientType").value("MOBILE"))
                .andExpect(jsonPath("$[0].current").value(false)), "$[0].id");

        as(admin, delete(PARTNERS + "/users/" + user.id() + "/sessions/" + UUID.randomUUID()))
                .andExpect(status().isNotFound());
        as(admin, delete(PARTNERS + "/users/" + user.id() + "/sessions/" + sessionId))
                .andExpect(status().isNoContent());
        mvc.perform(json(post(MOBILE + "/auth/refresh"), """
                {"refreshToken": "%s"}""".formatted(userTokens.refresh()))).andExpect(status().isUnauthorized());
        as(admin, get(PARTNERS + "/users/" + UUID.randomUUID() + "/sessions")).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ edge cases

    @Test
    void createTakesEveryOptionalField() throws Exception {
        Tokens admin = panelUser("ADMIN");
        as(admin, json(post(PARTNERS + "/users"), """
                {"fullName": " Pending One ", "phoneNumber": "%s", "email": "", "locale": "en",
                 "status": "PENDING", "roles": ["COURIER"]}""".formatted(TestData.phone())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fullName").value("Pending One"))
                .andExpect(jsonPath("$.email").isEmpty())
                .andExpect(jsonPath("$.locale").value("en"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.roles[0]").value("COURIER"));
    }

    @Test
    void updateWithUnchangedValuesKeepsTheUserAsIs() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser user = user().create();
        Tokens userTokens = mobileSignIn(user);
        patchUser(admin, user.id(), """
                {"phoneNumber": "%s", "email": "%s", "status": "ACTIVE"}""".formatted(user.phone(),
                user.email().toUpperCase()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneVerified").value(true))
                .andExpect(jsonPath("$.email").value(user.email().toUpperCase()));
        mvc.perform(bearer(get(MOBILE + "/me"), userTokens.access())).andExpect(status().isOk());
    }

    @Test
    void phoneChangedByAnAdminIsUnverifiedForTheUser() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser vendor = user().roles("VENDOR", "CUSTOMER").password(PASSWORD).create();
        Tokens vendorTokens = partnersLogin(vendor);
        Tokens mobile = mobileSignIn(vendor);
        patchUser(admin, vendor.id(), """
                {"phoneNumber": "%s"}""".formatted(TestData.phone()))
                .andExpect(status().isOk());
        mvc.perform(bearer(get(PARTNERS + "/users/me"), vendorTokens.access()))
                .andExpect(jsonPath("$.phoneVerified").value(false));
        mvc.perform(bearer(get(MOBILE + "/me"), mobile.access()))
                .andExpect(jsonPath("$.phoneVerified").value(false));
    }

    @Test
    void blankFiltersAreIgnoredAndUnknownSortIsRejected() throws Exception {
        Tokens admin = panelUser("ADMIN");
        as(admin, get(PARTNERS + "/users").param("q", "  ").param("role", " ").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)));
        as(admin, get(PARTNERS + "/users").param("q", "100%_\\").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        as(admin, get(PARTNERS + "/users").param("sort", "passwordHashX"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_sort"));
    }

    @Test
    void adminCannotResetOwnPasswordHere() throws Exception {
        TestUser adminUser = user().roles("ADMIN").password(PASSWORD).create();
        Tokens admin = partnersLogin(adminUser);
        as(admin, json(put(PARTNERS + "/users/" + adminUser.id() + "/password"), """
                {"password": "another-pass-1"}"""))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("cannot_change_own_account"));
    }
}
