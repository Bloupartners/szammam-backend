package com.szammam.identity.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** Which own-profile field a {@link ProfileChange} changes. */
public enum ProfileField implements DbEnum {
    FULL_NAME, EMAIL;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<ProfileField> {
        public JpaConverter() {
            super(ProfileField.class);
        }
    }
}
