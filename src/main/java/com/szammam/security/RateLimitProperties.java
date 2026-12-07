package com.szammam.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code szammam.rate-limit.*}: requests per {@code window} before the API answers 429.
 * Per client IP for code requests and panel logins, plus one global limit on code
 * requests (SMS pumping).
 */
@ConfigurationProperties("szammam.rate-limit")
public record RateLimitProperties(@DefaultValue("1m") Duration window, @DefaultValue("10") int otpPerIp,
		@DefaultValue("20") int loginPerIp, @DefaultValue("200") int otpGlobal) {
}
