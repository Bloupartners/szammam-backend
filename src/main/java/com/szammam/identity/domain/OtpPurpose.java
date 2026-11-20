package com.szammam.identity.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

public enum OtpPurpose implements DbEnum {
    LOGIN, PHONE_VERIFICATION, PHONE_CHANGE, EMAIL_CHANGE;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<OtpPurpose> {
        public JpaConverter() {
            super(OtpPurpose.class);
        }
    }
}
