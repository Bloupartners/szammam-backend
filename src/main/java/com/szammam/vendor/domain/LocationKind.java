package com.szammam.vendor.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** A fixed selling point, or a stop on a route. */
public enum LocationKind implements DbEnum {
    FIXED_POINT, ROUTE_STOP;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<LocationKind> {
        public JpaConverter() {
            super(LocationKind.class);
        }
    }
}
