package com.szammam.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;

/** Findings 1-5 of the auth security review: brute force, races and session lifetime. */
class AuthHardeningApiTest extends AbstractApiTest {

    /** Runs the call n times at once (all threads start together) and returns the HTTP statuses. */
    private static List<Integer> inParallel(int n, Callable<Integer> call) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get());
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    private ResultActions verifyOtp(String phone, String code) throws Exception {
        return mvc.perform(json(post(MOBILE + "/auth/otp/verify"), """
                {"phoneNumber": "%s", "code": "%s", "fullName": "X"}""".formatted(phone, code)));
    }

    private ResultActions requestOtp(String phone) throws Exception {
        return mvc.perform(json(post(MOBILE + "/auth/otp/request"), """
                {"phoneNumber": "%s"}""".formatted(phone)));
    }

    private ResultActions mobileRefresh(String token) throws Exception {
        return mvc.perform(json(post(MOBILE + "/auth/refresh"), """
                {"refreshToken": "%s"}""".formatted(token)));
    }

    // ------------------------------------------------------------------ 1. OTP attempts under concurrency

    @Test
    void parallelGuessesCannotExceedTheAttemptLimit() throws Exception {
        String phone = TestData.phone();
        String code = requestLoginOtp(MOBILE, phone);
        String wrong = code.equals("000000") ? "111111" : "000000";

        List<Integer> statuses = inParallel(20,
                () -> verifyOtp(phone, wrong).andReturn().getResponse().getStatus());

        assertThat(statuses.stream().filter(s -> s == 400).count()).as("guesses actually checked").isEqualTo(5);
        assertThat(statuses.stream().filter(s -> s == 429).count()).isEqualTo(15);
        assertThat(jdbc.queryForObject("SELECT attempts FROM otp_codes WHERE phone_number = ?", Integer.class, phone))
                .isEqualTo(5);
        verifyOtp(phone, code).andExpect(status().isTooManyRequests());
    }

    // ------------------------------------------------------------------ 2. one refresh token, one successor

    @Test
    void parallelRefreshesOfOneTokenYieldOneSession() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());

        List<String> bodies = new ArrayList<>();
        List<Integer> statuses = inParallel(5, () -> {
            var response = mobileRefresh(tokens.refresh()).andReturn().getResponse();
            if (response.getStatus() == 200) {
                synchronized (bodies) {
                    bodies.add(response.getContentAsString());
                }
            }
            return response.getStatus();
        });

        assertThat(statuses.stream().filter(s -> s == 200).count()).isEqualTo(1);
        assertThat(statuses.stream().filter(s -> s == 401).count()).isEqualTo(4);
        String successor = com.jayway.jsonpath.JsonPath.read(bodies.getFirst(), "$.refreshToken");
        mobileRefresh(successor).andExpect(status().isOk());
    }

    @Test
    void justRotatedTokenIsRefusedWithoutSigningEveryoneOut() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        String successor = read(mobileRefresh(tokens.refresh()).andExpect(status().isOk()), "$.refreshToken");

        clock.advance(Duration.ofSeconds(5));
        mobileRefresh(tokens.refresh())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_refresh_token"));
        mobileRefresh(successor).andExpect(status().isOk());
    }

    @Test
    void reuseAfterTheGraceWindowSignsEveryoneOut() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        String successor = read(mobileRefresh(tokens.refresh()).andExpect(status().isOk()), "$.refreshToken");

        clock.advance(Duration.ofSeconds(11));
        mobileRefresh(tokens.refresh()).andExpect(status().isUnauthorized());
        mobileRefresh(successor).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ 3. codes per phone

    @Test
    void aPhoneGetsAtMostFiveCodesAnHour() throws Exception {
        String phone = TestData.phone();
        for (int i = 0; i < 5; i++) {
            requestOtp(phone).andExpect(status().isAccepted());
            clock.advance(Duration.ofSeconds(61));
        }
        requestOtp(phone)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("otp_limit"))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        clock.advance(Duration.ofMinutes(56));
        requestOtp(phone).andExpect(status().isAccepted());
    }

    @Test
    void aPhoneGetsAtMostTenCodesADay() throws Exception {
        String phone = TestData.phone();
        for (int i = 0; i < 10; i++) {
            requestOtp(phone).andExpect(status().isAccepted());
            clock.advance(Duration.ofMinutes(61));
        }
        requestOtp(phone)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("otp_limit"));

        clock.advance(Duration.ofHours(14));
        requestOtp(phone).andExpect(status().isAccepted());
    }

    @Test
    void phoneChangeCodesAreCappedToo() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        String target = TestData.phone();
        for (int i = 0; i < 5; i++) {
            mvc.perform(bearer(json(post(MOBILE + "/me/phone"), """
                    {"phoneNumber": "%s"}""".formatted(target)), tokens.access())).andExpect(status().isAccepted());
            clock.advance(Duration.ofSeconds(61));
        }
        mvc.perform(bearer(json(post(MOBILE + "/me/phone"), """
                {"phoneNumber": "%s"}""".formatted(target)), tokens.access()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("otp_limit"));
    }

    // ------------------------------------------------------------------ 4. access token ends with its session

    @Test
    void endingASessionEndsItsAccessToken() throws Exception {
        String phone = TestData.phone();
        Tokens first = mobileSignIn(phone);
        clock.advance(Duration.ofSeconds(61));
        Tokens second = mobileSignIn(phone);
        String firstId = read(mvc.perform(bearer(get(MOBILE + "/sessions"), second.access())), "$[1].id");

        mvc.perform(bearer(delete(MOBILE + "/sessions/" + firstId), second.access())).andExpect(status().isNoContent());

        mvc.perform(bearer(get(MOBILE + "/me"), first.access())).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(MOBILE + "/me"), second.access())).andExpect(status().isOk());
    }

    @Test
    void logoutEndsTheAccessTokenAndRotationRetiresTheOldOne() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        ResultActions rotated = mobileRefresh(tokens.refresh()).andExpect(status().isOk());
        mvc.perform(bearer(get(MOBILE + "/me"), tokens.access())).andExpect(status().isUnauthorized());

        String access = read(rotated, "$.accessToken");
        mvc.perform(bearer(get(MOBILE + "/me"), access)).andExpect(status().isOk());
        mvc.perform(json(post(MOBILE + "/auth/logout"), """
                {"refreshToken": "%s"}""".formatted(read(rotated, "$.refreshToken"))))
                .andExpect(status().isNoContent());
        mvc.perform(bearer(get(MOBILE + "/me"), access)).andExpect(status().isUnauthorized());
    }

    @Test
    void passwordChangeEndsTheOtherSessionsAccessTokens() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens other = partnersLogin(vendor);
        Tokens current = partnersLogin(vendor);
        mvc.perform(bearer(json(post(PARTNERS + "/users/me/password"), """
                {"currentPassword": "%s", "newPassword": "brand-new-password"}""".formatted(PASSWORD)),
                current.access())).andExpect(status().isNoContent());

        mvc.perform(bearer(get(PARTNERS + "/users/me"), other.access())).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(PARTNERS + "/users/me"), current.access())).andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ 5. password guessing

    @Test
    void fiveWrongPasswordsLockTheAccountForFifteenMinutes() throws Exception {
        TestUser admin = user().roles("ADMIN").password(PASSWORD).create();
        for (int i = 0; i < 5; i++) {
            partnersLoginRequest(admin.phone(), "wrong-password-" + i)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("invalid_credentials"));
        }

        partnersLoginRequest(admin.phone(), PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("too_many_attempts"))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
        partnersLoginRequest(admin.email(), "another-wrong-1").andExpect(status().isTooManyRequests());

        clock.advance(Duration.ofMinutes(16));
        partnersLoginRequest(admin.phone(), PASSWORD).andExpect(status().isOk());
    }

    @Test
    void aSuccessfulLoginClearsEarlierFailures() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        for (int i = 0; i < 4; i++) {
            partnersLoginRequest(vendor.phone(), "wrong-password-" + i).andExpect(status().isUnauthorized());
        }
        clock.advance(Duration.ofSeconds(1));
        partnersLoginRequest(vendor.phone(), PASSWORD).andExpect(status().isOk());
        clock.advance(Duration.ofSeconds(1));
        for (int i = 0; i < 4; i++) {
            partnersLoginRequest(vendor.phone(), "wrong-again-" + i).andExpect(status().isUnauthorized());
        }
        partnersLoginRequest(vendor.phone(), PASSWORD).andExpect(status().isOk());
    }

    @Test
    void failedLoginsAreAudited() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        partnersLoginRequest(vendor.phone(), "wrong-password-x").andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'login_failed' AND entity_id = ?", Integer.class,
                vendor.id().toString())).isEqualTo(1);
    }
}
