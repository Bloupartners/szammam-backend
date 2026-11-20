package com.szammam.vendor.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** Whether a courier works for their vendor at the moment; inactive couriers get no deliveries. */
public enum CourierStatus implements DbEnum {
    ACTIVE, INACTIVE;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<CourierStatus> {
        public JpaConverter() {
            super(CourierStatus.class);
        }
    }
}
