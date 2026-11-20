package com.szammam.identity.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** How a {@link ProfileChange} is confirmed. */
public enum ConfirmationType implements DbEnum {
    EMAIL_LINK, SMS_OTP, OWNER_APPROVAL;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<ConfirmationType> {
        public JpaConverter() {
            super(ConfirmationType.class);
        }
    }
}
