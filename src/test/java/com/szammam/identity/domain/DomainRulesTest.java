package com.szammam.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.szammam.common.web.ApiException;
import com.szammam.identity.service.Passwords;
import com.szammam.identity.service.PhoneNumbers;

/** Small domain rules that need no database. */
class DomainRulesTest {

    private static final Instant NOW = Instant.parse("2026-11-20T10:00:00Z");

    @Test
    void enumsAreStoredAsTheirLowercaseDatabaseValue() {
        OtpPurpose.JpaConverter converter = new OtpPurpose.JpaConverter();
        assertThat(converter.convertToDatabaseColumn(OtpPurpose.EMAIL_CHANGE)).isEqualTo("email_change");
        assertThat(converter.convertToEntityAttribute("phone_change")).isEqualTo(OtpPurpose.PHONE_CHANGE);
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
        assertThatThrownBy(() -> converter.convertToEntityAttribute("teleport"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("OtpPurpose");
    }

    @Test
    void profileChangeIsDecidedOnce() {
        ProfileChange change = new ProfileChange(UUID.randomUUID(), ProfileField.EMAIL, "a@example.com",
                ConfirmationType.SMS_OTP, null, NOW.plusSeconds(60));
        assertThat(change.isOpen(NOW)).isTrue();
        assertThat(change.isOpen(NOW.plusSeconds(60))).isFalse();

        assertThatThrownBy(() -> change.decide(ProfileChangeStatus.PENDING, null, NOW))
                .isInstanceOf(IllegalStateException.class);
        change.decide(ProfileChangeStatus.REJECTED, null, NOW);
        assertThat(change.isOpen(NOW)).isFalse();
        assertThatThrownBy(() -> change.decide(ProfileChangeStatus.CONFIRMED, null, NOW))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refreshTokenRevocationKeepsTheFirstMoment() {
        RefreshToken token = new RefreshToken(UUID.randomUUID(), null, ClientType.MOBILE, "h", NOW.plusSeconds(60));
        assertThat(token.isActive(NOW)).isTrue();
        token.revoke(NOW);
        token.revoke(NOW.plusSeconds(5));
        assertThat(token.getRevokedAt()).isEqualTo(NOW);
        assertThat(token.isActive(NOW)).isFalse();
    }

    @Test
    void otpCodeExpiresExactlyAtItsExpiry() {
        OtpCode code = new OtpCode(null, "+48500000000", "hash", OtpPurpose.LOGIN, NOW);
        assertThat(code.isExpired(NOW.minusMillis(1))).isFalse();
        assertThat(code.isExpired(NOW)).isTrue();
    }

    @Test
    void userRolesAreGrantedOnceAndRevocable() {
        User user = new User("X", "+48500000000");
        assertThat(user.hasRole(Role.VENDOR)).isFalse();
        assertThat(user.revokeRole(Role.VENDOR)).isFalse();
    }

    @Test
    void passwordPolicy() {
        Passwords.validate("ten-chars!");
        Passwords.validate("ł".repeat(36)); // 72 bytes
        for (String weak : new String[] { null, "short", "          ", "ł".repeat(37) }) {
            assertThatThrownBy(() -> Passwords.validate(weak)).isInstanceOf(ApiException.class)
                    .extracting("code").isEqualTo("weak_password");
        }
    }

    @Test
    void phoneNumbersAreNormalisedToE164() {
        assertThat(PhoneNumbers.normalize(" +48 (500) 000-101 ")).isEqualTo("+48500000101");
        for (String bad : new String[] { null, "", "500000101", "+0500000101", "+48 500 abc" }) {
            assertThatThrownBy(() -> PhoneNumbers.normalize(bad)).isInstanceOf(ApiException.class)
                    .extracting("code").isEqualTo("invalid_phone");
        }
    }
}
