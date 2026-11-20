package com.szammam.identity.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** State of a {@link ProfileChange}; SUPERSEDED = replaced by a newer request for the same field. */
public enum ProfileChangeStatus implements DbEnum {
    PENDING, CONFIRMED, REJECTED, SUPERSEDED;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<ProfileChangeStatus> {
        public JpaConverter() {
            super(ProfileChangeStatus.class);
        }
    }
}
