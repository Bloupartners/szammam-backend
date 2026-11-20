package com.szammam.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

/** Error bodies that are hard to provoke over HTTP (races) or need exact headers. */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void concurrentDuplicateBecomesAConflictWithoutDatabaseDetails() {
        ProblemDetail problem = handler.handleIntegrity(
                new DataIntegrityViolationException("duplicate key value violates users_phone_number_live_uq"));
        assertThat(problem.getStatus()).isEqualTo(409);
        assertThat(problem.getProperties()).containsEntry("code", "data_conflict");
        assertThat(problem.getDetail()).doesNotContain("users_phone_number_live_uq");
    }

    @Test
    void retryAfterIsWholeSecondsAndAtLeastOne() {
        ResponseEntity<ProblemDetail> response = handler.handleApi(
                ApiException.tooManyRequests("otp_cooldown", "wait", Duration.ofMillis(200)));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("1");

        assertThat(handler.handleApi(ApiException.conflict("x", "y")).getHeaders().containsHeader(HttpHeaders.RETRY_AFTER))
                .isFalse();
    }
}
