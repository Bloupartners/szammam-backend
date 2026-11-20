package com.szammam.api.partners;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.audit.service.AuditService;
import com.szammam.audit.web.AuditLogResponse;
import com.szammam.common.web.PageResponse;
import com.szammam.identity.domain.Role;
import com.szammam.identity.service.RoleService;

import lombok.RequiredArgsConstructor;

/** ADMIN and OWNER: role dictionary and audit log (every field). */
@RestController
@RequestMapping("/api/partners/v1")
@RequiredArgsConstructor
class PartnersAdminController {

    private final RoleService roleService;
    private final AuditService auditService;

    record RoleView(short id, String code, String name) {

        static RoleView from(Role role) {
            return new RoleView(role.getId(), role.getCode(), role.getName());
        }
    }

    @GetMapping("/roles")
    List<RoleView> roles() {
        return roleService.findAll().stream().map(RoleView::from).toList();
    }

    @GetMapping("/audit-logs")
    PageResponse<AuditLogResponse> auditLogs(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) UUID actorUserId,
            @RequestParam(required = false) String action,
            @PageableDefault(size = 50, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return PageResponse.of(auditService.search(entityType, entityId, actorUserId, action, pageable),
                AuditLogResponse::from);
    }
}
