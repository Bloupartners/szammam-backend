package com.szammam.security;

import java.time.Duration;

import com.szammam.AbstractApiTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IpRateLimitTest extends AbstractApiTest {

	@Autowired
	private IpRateLimitFilter limiter;

	@Autowired
	private RateLimitProperties limits;

	private ResultActions otp(String surface, String ip) throws Exception {
		return mvc.perform(json(post(surface + "/auth/otp/request"), """
				{"phoneNumber": "+48%09d"}""".formatted((long) (Math.random() * 1_000_000_000L))).with(request -> {
			request.setRemoteAddr(ip);
			return request;
		}));
	}

	private ResultActions login(String ip) throws Exception {
		return mvc.perform(json(post(PARTNERS + "/auth/login"), """
				{"login": "nobody@example.com", "password": "x"}""").with(request -> {
			request.setRemoteAddr(ip);
			return request;
		}));
	}

	@Test
	void otpRequestsOverThePerIpLimitGet429UntilTheWindowPasses() throws Exception {
		for (int i = 0; i < limits.otpPerIp(); i++) {
			otp(MOBILE, "10.0.0.1").andExpect(status().isAccepted());
		}
		otp(MOBILE, "10.0.0.1").andExpect(status().isTooManyRequests())
			.andExpect(header().exists("Retry-After"))
			.andExpect(jsonPath("$.code").value("too_many_attempts"));
		otp(LANDING, "10.0.0.1").andExpect(status().isTooManyRequests());

		otp(MOBILE, "10.0.0.2").andExpect(status().isAccepted());

		clock.advance(limits.window().plus(Duration.ofSeconds(1)));
		otp(MOBILE, "10.0.0.1").andExpect(status().isAccepted());
	}

	@Test
	void loginsOverThePerIpLimitGet429() throws Exception {
		for (int i = 0; i < limits.loginPerIp(); i++) {
			login("10.0.1.1").andExpect(status().isUnauthorized());
		}
		login("10.0.1.1").andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
		login("10.0.1.2").andExpect(status().isUnauthorized());
	}

	@Test
	void globalOtpLimitAppliesAcrossIps() throws Exception {
		limiter.reset();
		for (int i = 0; i < limits.otpGlobal(); i++) {
			// Spread over enough addresses that no single one reaches its own limit.
			otp(MOBILE, "10.1." + (i / 5) + "." + (i % 5)).andExpect(status().isAccepted());
		}
		otp(MOBILE, "10.2.0.1").andExpect(status().isTooManyRequests());
	}

}
