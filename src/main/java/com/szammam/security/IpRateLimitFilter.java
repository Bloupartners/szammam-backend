package com.szammam.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Fixed-window rate limit per client IP on code requests and panel logins, and a global
 * one on code requests, so a script cannot pump SMS across many phone numbers.
 *
 * <p>
 * shortcut: in memory (per instance) and keyed on {@code getRemoteAddr()}, which is the
 * proxy until {@code server.forward-headers-strategy} is configured; move to the gateway
 * or a shared store when running several instances.
 */
@Component
@Order(-200) // before the Spring Security chain (-100)
public class IpRateLimitFilter extends OncePerRequestFilter {

	private static final String GLOBAL_OTP = "otp:global";

	private final RateLimitProperties limits;

	private final Clock clock;

	private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

	private volatile Instant lastSweep = Instant.EPOCH;

	IpRateLimitFilter(RateLimitProperties limits, Clock clock) {
		this.limits = limits;
		this.clock = clock;
	}

	/** Forgets all counters (tests). */
	public void reset() {
		windows.clear();
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Duration retryAfter = retryAfter(request);
		if (retryAfter == null) {
			chain.doFilter(request, response);
			return;
		}
		response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
		response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(Math.max(1, retryAfter.toSeconds())));
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.getWriter().write("""
				{"type":"about:blank","title":"Too Many Requests","status":429,\
				"detail":"Too many requests, try again later","code":"too_many_attempts"}""");
	}

	/** Time until the blocking window ends, or null when the request may proceed. */
	private Duration retryAfter(HttpServletRequest request) {
		if (!"POST".equals(request.getMethod())) {
			return null;
		}
		String path = request.getRequestURI();
		boolean otp = path.endsWith("/auth/otp/request");
		if (!otp && !path.endsWith("/auth/login")) {
			return null;
		}
		Instant now = clock.instant();
		sweep(now);
		Duration blocked = hit((otp ? "otp:" : "login:") + request.getRemoteAddr(),
				otp ? limits.otpPerIp() : limits.loginPerIp(), now);
		if (blocked == null && otp) {
			blocked = hit(GLOBAL_OTP, limits.otpGlobal(), now);
		}
		return blocked;
	}

	/** Counts one request; returns the time left in the window when over the limit. */
	private Duration hit(String key, int max, Instant now) {
		Window window = windows.compute(key, (k, current) -> current == null || !now.isBefore(current.end())
				? new Window(now.plus(limits.window()), 1) : new Window(current.end(), current.count() + 1));
		return window.count() > max ? Duration.between(now, window.end()) : null;
	}

	private void sweep(Instant now) {
		if (Duration.between(lastSweep, now).compareTo(limits.window()) >= 0) {
			lastSweep = now;
			windows.values().removeIf(window -> !now.isBefore(window.end()));
		}
	}

	private record Window(Instant end, int count) {
	}

}
