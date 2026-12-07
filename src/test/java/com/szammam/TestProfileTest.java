package com.szammam;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

/** The shared API-test context runs with profile {@code test} and its overrides. */
class TestProfileTest extends AbstractApiTest {

	@Autowired
	Environment environment;

	@Test
	void runsWithTheTestProfileAndItsOverrides() {
		assertThat(environment.getActiveProfiles()).contains("test");
		assertThat(environment.getProperty("szammam.security.jwt.secret"))
			.isEqualTo("dGVzdC1vbmx5LWp3dC1zZWNyZXQtdGhhdC1pcy1sb25nLWVub3VnaC0xMjM0NTY3OA==");
	}

}
