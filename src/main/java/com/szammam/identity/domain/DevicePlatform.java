package com.szammam.identity.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

public enum DevicePlatform implements DbEnum {
    ANDROID, IOS, WEB;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<DevicePlatform> {
        public JpaConverter() {
            super(DevicePlatform.class);
        }
    }
}
