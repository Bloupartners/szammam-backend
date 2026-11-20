package com.szammam.audit.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.szammam.audit.domain.AuditLog;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long>, JpaSpecificationExecutor<AuditLog> {

    List<AuditLog> findAllByActionAndEntityTypeAndEntityIdAndCreatedAtAfterOrderByCreatedAtAsc(String action,
            String entityType, String entityId, Instant after);
}
