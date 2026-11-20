package com.szammam.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;
import com.szammam.identity.config.OwnerProperties;

/**
 * The first OWNER is created on startup from {@code szammam.owner.*}. Runs in a rolled-back transaction that first
 * removes every OWNER, so each test starts from "no owner yet".
 */
@Transactional
class OwnerBootstrapTest extends AbstractApiTest {

    @Autowired
    OwnerBootstrap ownerBootstrap;

    @BeforeEach
    void noOwnerYet() {
        jdbc.update("DELETE FROM user_roles WHERE role_id = (SELECT id FROM roles WHERE code = 'OWNER')");
    }

    private UUID ownerId() {
        return jdbc.queryForObject("""
                SELECT u.id FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN roles r ON r.id = ur.role_id
                WHERE r.code = 'OWNER' AND u.deleted_at IS NULL""", UUID.class);
    }

    @Test
    void createsTheOwnerWhenNoneExists() {
        String phone = TestData.phone();
        boolean created = ownerBootstrap.bootstrap(new OwnerProperties(phone, PASSWORD, "Olga Owner", TestData.email()));

        assertThat(created).isTrue();
        UUID id = ownerId();
        assertThat(jdbc.queryForObject("SELECT phone_number || ':' || status || ':' || full_name FROM users WHERE id = ?",
                String.class, id)).isEqualTo(phone + ":active:Olga Owner");
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, id);
        assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'bootstrap_owner' AND entity_id = ?",
                Integer.class, id.toString())).isEqualTo(1);

        assertThat(ownerBootstrap.bootstrap(new OwnerProperties(TestData.phone(), PASSWORD, "Second", null)))
                .as("runs only while there is no owner").isFalse();
    }

    @Test
    void promotesAnExistingUserWithThatPhone() {
        TestUser existing = user().roles("CUSTOMER").create();
        assertThat(ownerBootstrap.bootstrap(new OwnerProperties(existing.phone(), PASSWORD, "Ignored", null))).isTrue();

        assertThat(ownerId()).isEqualTo(existing.id());
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, existing.id());
        assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
    }

    @Test
    void doesNothingWhenNotConfigured() {
        assertThat(ownerBootstrap.bootstrap(new OwnerProperties(null, null, null, null))).isFalse();
        assertThat(ownerBootstrap.bootstrap(new OwnerProperties(" ", null, null, null))).isFalse();
    }

    @Test
    void refusesAWeakOrMissingPassword() {
        assertThatThrownBy(() -> ownerBootstrap.bootstrap(new OwnerProperties(TestData.phone(), null, "O", null)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("szammam.owner.password");
        assertThatThrownBy(() -> ownerBootstrap.bootstrap(new OwnerProperties(TestData.phone(), "short", "O", null)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("szammam.owner.password");
    }

    @Test
    void blankNameAndEmailFallBackToDefaults() {
        String phone = TestData.phone();
        assertThat(ownerBootstrap.bootstrap(new OwnerProperties(phone, PASSWORD, " ", " "))).isTrue();
        assertThat(jdbc.queryForObject("SELECT full_name || ':' || coalesce(email, '-') FROM users WHERE id = ?",
                String.class, ownerId())).isEqualTo("Owner:-");
    }

    @Autowired
    OwnerBootstrapRunner ownerBootstrapRunner;

    @Test
    void runnerUsesTheConfiguredPropertiesWhichAreEmptyInTests() {
        long before = jdbc.queryForObject("SELECT count(*) FROM users", Long.class);
        ownerBootstrapRunner.run(null);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Long.class)).isEqualTo(before);
    }
}
