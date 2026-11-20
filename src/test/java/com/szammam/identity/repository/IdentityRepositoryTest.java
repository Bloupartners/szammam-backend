package com.szammam.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.szammam.TestData;
import com.szammam.TestcontainersConfiguration;
import com.szammam.audit.domain.AuditLog;
import com.szammam.audit.repository.AuditLogRepository;
import com.szammam.identity.domain.ClientType;
import com.szammam.identity.domain.Device;
import com.szammam.identity.domain.DevicePlatform;
import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.domain.RefreshToken;
import com.szammam.identity.domain.Role;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;

import jakarta.persistence.EntityManager;

/**
 * Maps all 7 tier-1 entities against the szammam-db schema on PostgreSQL: native enum types, DB timestamps,
 * composite keys, soft delete, unique constraints, JSONB and INET columns.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class IdentityRepositoryTest {

    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired UserRoleRepository userRoles;
    @Autowired OtpCodeRepository otpCodes;
    @Autowired DeviceRepository devices;
    @Autowired RefreshTokenRepository refreshTokens;
    @Autowired AuditLogRepository auditLogs;
    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;

    private User newUser() {
        return users.saveAndFlush(new User("Jan Kowalski", TestData.phone()));
    }

    @Test
    void rolesAreSeededBySzammamDb() {
        assertThat(roles.findAll()).extracting(Role::getCode)
                .containsExactlyInAnyOrder("ADMIN", "VENDOR", "COURIER", "CUSTOMER", "OWNER");
    }

    @Test
    void userIsPersistedWithDefaultsTimestampsAndLowercaseEnum() {
        User user = newUser();
        em.clear();

        User loaded = users.findById(user.getId()).orElseThrow();
        assertThat(loaded.getId().version()).isEqualTo(7);
        assertThat(loaded.getStatus()).isEqualTo(UserStatus.PENDING);
        assertThat(loaded.getLocale()).isEqualTo("pl");
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(loaded.getUpdatedAt()).isNotNull();
        assertThat(jdbc.queryForObject("select status from users where id = ?", String.class, user.getId()))
                .isEqualTo("pending");
    }

    @Test
    void userRoleUsesCompositeKeyAndRecordsGrant() {
        User admin = newUser();
        User user = newUser();
        user.grantRole(roles.findByCode(Role.VENDOR).orElseThrow(), admin.getId());
        users.flush();
        em.clear();

        var granted = userRoles.findAllByUserIdWithRole(user.getId());
        assertThat(granted).singleElement().satisfies(ur -> {
            assertThat(ur.getRole().getCode()).isEqualTo(Role.VENDOR);
            assertThat(ur.getGrantedBy()).isEqualTo(admin.getId());
            assertThat(ur.getGrantedAt()).isNotNull();
        });

        User reloaded = users.findById(user.getId()).orElseThrow();
        assertThat(reloaded.revokeRole(Role.VENDOR)).isTrue();
        users.flush();
        assertThat(userRoles.findAllByUserIdWithRole(user.getId())).isEmpty();
    }

    @Test
    void softDeletedUserIsHiddenAndFreesThePhoneNumber() {
        User user = newUser();
        user.markDeleted(Instant.now());
        users.flush();
        em.clear();

        assertThat(users.findById(user.getId())).isEmpty();
        assertThat(users.findByPhoneNumber(user.getPhoneNumber())).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from users where id = ?", Long.class, user.getId()))
                .isOne();

        User replacement = users.saveAndFlush(new User("New Owner", user.getPhoneNumber()));
        assertThat(replacement.getId()).isNotEqualTo(user.getId());
    }

    @Test
    void duplicateLivePhoneNumberIsRejected() {
        User user = newUser();
        assertThatThrownBy(() -> users.saveAndFlush(new User("Someone Else", user.getPhoneNumber())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void latestUnusedOtpIsFoundAndAttemptsAreStored() {
        User user = newUser();
        Instant expires = Instant.now().plus(Duration.ofMinutes(5));
        otpCodes.saveAndFlush(new OtpCode(user.getId(), user.getPhoneNumber(), "old-hash", OtpPurpose.LOGIN, expires));
        OtpCode latest = otpCodes.saveAndFlush(
                new OtpCode(user.getId(), user.getPhoneNumber(), "new-hash", OtpPurpose.LOGIN, expires));
        otpCodes.saveAndFlush(new OtpCode(user.getId(), user.getPhoneNumber(), "other", OtpPurpose.PHONE_CHANGE, expires));

        OtpCode found = otpCodes
                .findFirstByPhoneNumberAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(user.getPhoneNumber(), OtpPurpose.LOGIN)
                .orElseThrow();
        assertThat(found.getId()).isEqualTo(latest.getId());

        found.registerAttempt();
        found.setUsedAt(Instant.now());
        otpCodes.flush();
        em.clear();
        OtpCode reloaded = otpCodes.findById(latest.getId()).orElseThrow();
        assertThat(reloaded.getAttempts()).isEqualTo((short) 1);
        assertThat(reloaded.getUsedAt()).isNotNull();
        assertThat(jdbc.queryForObject("select purpose from otp_codes where id = ?", String.class, latest.getId()))
                .isEqualTo("login");
    }

    @Test
    void devicePushTokenIsUnique() {
        User user = newUser();
        Device device = new Device(user.getId(), DevicePlatform.ANDROID);
        device.setPushToken("token-" + UUID.randomUUID());
        devices.saveAndFlush(device);

        assertThat(devices.findByPushToken(device.getPushToken())).isPresent();
        assertThat(devices.findAllByUserIdOrderByCreatedAtDesc(user.getId())).hasSize(1);

        Device duplicate = new Device(user.getId(), DevicePlatform.IOS);
        duplicate.setPushToken(device.getPushToken());
        assertThatThrownBy(() -> devices.saveAndFlush(duplicate)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void refreshTokensCanBeListedAndRevokedForAUser() {
        User user = newUser();
        Device device = devices.saveAndFlush(new Device(user.getId(), DevicePlatform.WEB));
        Instant now = Instant.now();
        refreshTokens.saveAndFlush(new RefreshToken(user.getId(), device.getId(), ClientType.MOBILE, "hash-" + UUID.randomUUID(), now.plusSeconds(3600)));
        refreshTokens.saveAndFlush(new RefreshToken(user.getId(), null, ClientType.MOBILE, "hash-" + UUID.randomUUID(), now.plusSeconds(3600)));
        RefreshToken expired = refreshTokens.saveAndFlush(
                new RefreshToken(user.getId(), null, ClientType.MOBILE, "hash-" + UUID.randomUUID(), now.plusSeconds(60)));

        assertThat(refreshTokens.findActiveByUserId(user.getId(), now.plusSeconds(120))).hasSize(2)
                .doesNotContain(expired);
        assertThat(refreshTokens.revokeAllForUser(user.getId(), now)).isEqualTo(3);
        assertThat(refreshTokens.findActiveByUserId(user.getId(), now)).isEmpty();
    }

    @Test
    void auditLogStoresJsonAndIpAddress() throws Exception {
        User actor = newUser();
        AuditLog saved = auditLogs.saveAndFlush(AuditLog.builder()
                .actorUserId(actor.getId())
                .action("update")
                .entityType("users")
                .entityId(actor.getId().toString())
                .oldValues(Map.of("fullName", "Old"))
                .newValues(Map.of("fullName", "New", "phoneVerified", true))
                .ipAddress(InetAddress.getByName("192.168.1.10"))
                .userAgent("JUnit")
                .build());
        em.clear();

        AuditLog loaded = auditLogs.findById(saved.getId()).orElseThrow();
        assertThat(loaded.getId()).isPositive();
        assertThat(loaded.getNewValues()).containsEntry("fullName", "New").containsEntry("phoneVerified", true);
        assertThat(loaded.getIpAddress().getHostAddress()).isEqualTo("192.168.1.10");
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(jdbc.queryForObject("select new_values ->> 'fullName' from audit_logs where id = ?", String.class,
                saved.getId())).isEqualTo("New");
    }
}
