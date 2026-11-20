package com.szammam.audit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.InetAddress;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.szammam.audit.domain.AuditLog;
import com.szammam.audit.repository.AuditLogRepository;
import com.szammam.audit.web.AuditLogResponse;

/** What an audit entry records about the request it came from. */
class AuditServiceTest {

    private final AuditLogRepository repository = mock(AuditLogRepository.class);
    private final AuditService audit = new AuditService(repository, java.time.Clock.systemUTC());

    {
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static void currentRequest(String remoteAddr, String userAgent) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddr);
        if (userAgent != null) {
            request.addHeader("User-Agent", userAgent);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @Test
    void systemActionsHaveNoRequestDetails() {
        AuditLog log = audit.record(null, "bootstrap_owner", "users", UUID.randomUUID(), null, Map.of("a", 1));
        assertThat(log.getActorUserId()).isNull();
        assertThat(log.getIpAddress()).isNull();
        assertThat(log.getUserAgent()).isNull();
        assertThat(AuditLogResponse.from(log).ipAddress()).isNull();
    }

    @Test
    void requestIpAndShortenedUserAgentAreRecorded() throws Exception {
        currentRequest("2001:db8::1", "x".repeat(300));
        AuditLog log = audit.record(UUID.randomUUID(), "update", "users", 42L, null, null);
        assertThat(log.getIpAddress()).isEqualTo(InetAddress.getByName("2001:db8::1"));
        assertThat(log.getUserAgent()).hasSize(255);
        assertThat(log.getEntityId()).isEqualTo("42");
    }

    @Test
    void anythingButALiteralIpIsIgnoredWithoutADnsLookup() {
        currentRequest("example.com", null);
        AuditLog log = audit.record(null, "x", "users", "1", null, null);
        assertThat(log.getIpAddress()).isNull();
        assertThat(log.getUserAgent()).isNull();

        currentRequest("1.2.3.4.5", null);
        assertThat(audit.record(null, "x", "users", "1", null, null).getIpAddress()).isNull();
    }
}
