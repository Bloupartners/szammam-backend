package com.szammam.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidationException;

/** Access tokens: signed, short-lived, bound to one surface, and the secret is checked at startup. */
class JwtServiceTest {

    private static final String SECRET = Base64.getEncoder().encodeToString(new byte[32]);
    private static final Instant NOW = Instant.parse("2026-11-20T10:00:00Z");

    private static JwtService service(String secret, String issuer, Clock clock) {
        return new JwtService(new SecurityProperties(new SecurityProperties.Jwt(secret, issuer, Duration.ofMinutes(15)),
                new SecurityProperties.Cors(List.of(), List.of(), List.of()), new SecurityProperties.RefreshCookie(true)), clock);
    }

    private static JwtService service(Clock clock) {
        return service(SECRET, "szammam", clock);
    }

    @Test
    void issuedTokenCarriesUserSessionAndSurface() {
        JwtService jwt = service(Clock.fixed(NOW, ZoneOffset.UTC));
        UUID user = UUID.randomUUID();
        UUID session = UUID.randomUUID();

        JwtService.AccessToken token = jwt.issue(user, session, Surface.MOBILE);
        Jwt decoded = jwt.decoder(Surface.MOBILE).decode(token.value());

        assertThat(token.expiresInSeconds()).isEqualTo(900);
        assertThat(decoded.getSubject()).isEqualTo(user.toString());
        assertThat(decoded.getClaimAsString(JwtService.SESSION_CLAIM)).isEqualTo(session.toString());
        assertThat(decoded.getAudience()).containsExactly("mobile");
        assertThat(decoded.getIssuedAt()).isEqualTo(NOW);
        assertThat(decoded.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
    }

    @Test
    void tokenOfOneSurfaceIsRejectedByAnother() {
        JwtService jwt = service(Clock.fixed(NOW, ZoneOffset.UTC));
        String token = jwt.issue(UUID.randomUUID(), UUID.randomUUID(), Surface.LANDING).value();
        for (Surface other : List.of(Surface.MOBILE, Surface.PARTNERS)) {
            assertThatThrownBy(() -> jwt.decoder(other).decode(token)).isInstanceOf(JwtValidationException.class);
        }
    }

    @Test
    void expiredTokenIsRejectedAfterTheClockSkew() {
        String token = service(Clock.fixed(NOW, ZoneOffset.UTC))
                .issue(UUID.randomUUID(), UUID.randomUUID(), Surface.PARTNERS).value();
        JwtService later = service(Clock.fixed(NOW.plus(Duration.ofMinutes(15)).plusSeconds(31), ZoneOffset.UTC));
        assertThatThrownBy(() -> later.decoder(Surface.PARTNERS).decode(token))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void tokenFromAnotherIssuerOrKeyIsRejected() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        String otherIssuer = service(SECRET, "someone-else", clock)
                .issue(UUID.randomUUID(), UUID.randomUUID(), Surface.MOBILE).value();
        assertThatThrownBy(() -> service(clock).decoder(Surface.MOBILE).decode(otherIssuer))
                .isInstanceOf(JwtValidationException.class);

        String otherKey = service(Base64.getEncoder().encodeToString("x".repeat(32).getBytes()), "szammam", clock)
                .issue(UUID.randomUUID(), UUID.randomUUID(), Surface.MOBILE).value();
        assertThatThrownBy(() -> service(clock).decoder(Surface.MOBILE).decode(otherKey))
                .isInstanceOf(BadJwtException.class);
    }

    @Test
    void secretMustBeLongBase64() {
        Clock clock = Clock.systemUTC();
        assertThatThrownBy(() -> service(null, "szammam", clock)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not set");
        assertThatThrownBy(() -> service("  ", "szammam", clock)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not set");
        assertThatThrownBy(() -> service("not base64 !", "szammam", clock)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Base64");
        assertThatThrownBy(() -> service(Base64.getEncoder().encodeToString(new byte[31]), "szammam", clock))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("32 bytes");
    }

    @Test
    void authUserRoleHelpers() {
        AuthUser owner = new AuthUser(UUID.randomUUID(), UUID.randomUUID(), Surface.ADMIN, java.util.Set.of("OWNER"));
        AuthUser admin = new AuthUser(UUID.randomUUID(), UUID.randomUUID(), Surface.ADMIN, java.util.Set.of("ADMIN"));
        AuthUser vendor = new AuthUser(UUID.randomUUID(), UUID.randomUUID(), Surface.PARTNERS, java.util.Set.of("VENDOR"));
        assertThat(owner.isOwner()).isTrue();
        assertThat(owner.isAdmin()).isTrue();
        assertThat(admin.isOwner()).isFalse();
        assertThat(admin.isAdmin()).isTrue();
        assertThat(vendor.isAdmin()).isFalse();
        // admin rights exist only on the admin panel: an ADMIN + VENDOR account on the partners panel is a vendor
        AuthUser adminOnPartners = new AuthUser(UUID.randomUUID(), UUID.randomUUID(), Surface.PARTNERS,
                java.util.Set.of("ADMIN", "OWNER", "VENDOR"));
        assertThat(adminOnPartners.isAdmin()).isFalse();
        assertThat(adminOnPartners.isOwner()).isFalse();
        assertThat(adminOnPartners.hasRole("ADMIN")).isTrue();
        assertThat(new UserAuthentication(vendor).getCredentials()).isNull();
        assertThat(new UserAuthentication(vendor).getAuthorities()).extracting(Object::toString)
                .containsExactly("ROLE_VENDOR");
    }
}
