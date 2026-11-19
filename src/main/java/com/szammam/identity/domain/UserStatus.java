package com.szammam.identity.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

public enum UserStatus implements DbEnum {
    PENDING, ACTIVE, BLOCKED;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<UserStatus> {
        public JpaConverter() {
            super(UserStatus.class);
        }
    }
}
