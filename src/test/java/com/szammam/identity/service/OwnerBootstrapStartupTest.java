package com.szammam.identity.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;
import com.szammam.identity.config.OwnerProperties;

/**
 * The OWNER bootstrap the way it runs at startup: from the {@code ApplicationRunner}, with no transaction around it
 * (unlike {@link OwnerBootstrapTest}). The OWNER grants that exist are put aside before each test and put back after.
 */
class OwnerBootstrapStartupTest extends AbstractApiTest {

    @Autowired
    OwnerBootstrap ownerBootstrap;

    private List<Map<String, Object>> ownerGrants;

    @BeforeEach
    void noOwnerYet() {
        ownerGrants = jdbc.queryForList("""
                DELETE FROM user_roles WHERE role_id = (SELECT id FROM roles WHERE code = 'OWNER')
                RETURNING user_id, role_id, granted_by, granted_at""");
    }

    @AfterEach
    void restoreOwners() {
        jdbc.update("DELETE FROM user_roles WHERE role_id = (SELECT id FROM roles WHERE code = 'OWNER')");
        for (Map<String, Object> grant : ownerGrants) {
            jdbc.update("INSERT INTO user_roles (user_id, role_id, granted_by, granted_at) VALUES (?, ?, ?, ?)",
                    grant.get("user_id"), grant.get("role_id"), grant.get("granted_by"), grant.get("granted_at"));
        }
    }

    private void startUp(OwnerProperties properties) {
        new OwnerBootstrapRunner(properties, ownerBootstrap).run(null);
    }

    private String rolesOf(String phone) {
        return jdbc.queryForObject("""
                SELECT string_agg(r.code, ',' ORDER BY r.code) FROM users u
                JOIN user_roles ur ON ur.user_id = u.id JOIN roles r ON r.id = ur.role_id
                WHERE u.phone_number = ? AND u.deleted_at IS NULL""", String.class, phone);
    }

    private String passwordHashOf(String phone) {
        return jdbc.queryForObject("SELECT password_hash FROM users WHERE phone_number = ? AND deleted_at IS NULL",
                String.class, phone);
    }

    @Test
    void promotesAnExistingUserAtStartup() {
        TestUser existing = user().roles("ADMIN").status("pending").create();

        startUp(new OwnerProperties(existing.phone(), PASSWORD, null, null));

        assertThat(rolesOf(existing.phone())).isEqualTo("ADMIN,OWNER");
        assertThat(passwordEncoder.matches(PASSWORD, passwordHashOf(existing.phone()))).isTrue();
        assertThat(jdbc.queryForObject("SELECT status::text FROM users WHERE id = ?", String.class, existing.id()))
                .isEqualTo("active");
    }

    @Test
    void createsANewOwnerAtStartup() {
        String phone = TestData.phone();

        startUp(new OwnerProperties(phone, PASSWORD, "Olga Owner", null));

        assertThat(rolesOf(phone)).isEqualTo("OWNER");
        assertThat(passwordEncoder.matches(PASSWORD, passwordHashOf(phone))).isTrue();
    }
}
