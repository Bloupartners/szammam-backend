package com.szammam.identity.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** API surface that issued a session. A refresh token is only accepted by the surface that issued it. */
public enum ClientType implements DbEnum {
    PARTNERS, MOBILE, LANDING, ADMIN;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<ClientType> {
        public JpaConverter() {
            super(ClientType.class);
        }
    }
}
