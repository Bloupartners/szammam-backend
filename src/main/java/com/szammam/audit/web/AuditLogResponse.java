package com.szammam.audit.web;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.szammam.audit.domain.AuditLog;

public record AuditLogResponse(
        Long id,
        UUID actorUserId,
        String action,
        String entityType,
        String entityId,
        Map<String, Object> oldValues,
        Map<String, Object> newValues,
        String ipAddress,
        String userAgent,
        Instant createdAt) {

    public static AuditLogResponse from(AuditLog log) {
        return new AuditLogResponse(log.getId(), log.getActorUserId(), log.getAction(), log.getEntityType(),
                log.getEntityId(), log.getOldValues(), log.getNewValues(),
                log.getIpAddress() == null ? null : log.getIpAddress().getHostAddress(),
                log.getUserAgent(), log.getCreatedAt());
    }
}
