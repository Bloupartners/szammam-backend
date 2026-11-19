package com.szammam.identity.web.dto;

import com.szammam.identity.domain.Role;

public record RoleResponse(Short id, String code, String name) {

    public static RoleResponse from(Role role) {
        return new RoleResponse(role.getId(), role.getCode(), role.getName());
    }
}
