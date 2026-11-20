package com.szammam.audit.service;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.szammam.audit.domain.AuditLog;
import com.szammam.audit.repository.AuditLogRepository;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/** Writes audit entries in the caller's transaction, so an audit row exists only if the change commits. */
@Service
@RequiredArgsConstructor
public class AuditService {

    private static final int USER_AGENT_MAX = 255;

    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    @Transactional
    public AuditLog record(UUID actorUserId, String action, String entityType, Object entityId,
            Map<String, Object> oldValues, Map<String, Object> newValues) {
        AuditLog.AuditLogBuilder builder = AuditLog.builder()
                .createdAt(clock.instant())
                .actorUserId(actorUserId)
                .action(action)
                .entityType(entityType)
                .entityId(String.valueOf(entityId))
                .oldValues(oldValues)
                .newValues(newValues);

        HttpServletRequest request = currentRequest();
        if (request != null) {
            builder.ipAddress(parseIp(request.getRemoteAddr()));
            String userAgent = request.getHeader("User-Agent");
            if (userAgent != null) {
                builder.userAgent(userAgent.length() > USER_AGENT_MAX ? userAgent.substring(0, USER_AGENT_MAX) : userAgent);
            }
        }
        return auditLogRepository.save(builder.build());
    }

    /** Entries with this action on this entity after the given moment, oldest first. */
    @Transactional(readOnly = true)
    public List<AuditLog> recent(String action, String entityType, Object entityId, Instant after) {
        return auditLogRepository.findAllByActionAndEntityTypeAndEntityIdAndCreatedAtAfterOrderByCreatedAtAsc(action,
                entityType, String.valueOf(entityId), after);
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> search(String entityType, String entityId, UUID actorUserId, String action,
            Pageable pageable) {
        Specification<AuditLog> spec = Specification.unrestricted();
        if (action != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("action"), action));
        }
        if (entityType != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("entityType"), entityType));
        }
        if (entityId != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("entityId"), entityId));
        }
        if (actorUserId != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("actorUserId"), actorUserId));
        }
        return auditLogRepository.findAll(spec, pageable);
    }

    private static HttpServletRequest currentRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs
                ? attrs.getRequest()
                : null;
    }

    /** Only literal IP addresses are accepted, so this never triggers a DNS lookup. */
    private static InetAddress parseIp(String address) {
        if (address == null || !address.matches("[0-9a-fA-F.:]+")) {
            return null;
        }
        try {
            return InetAddress.getByName(address);
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
