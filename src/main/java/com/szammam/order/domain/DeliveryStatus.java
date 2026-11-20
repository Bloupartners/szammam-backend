package com.szammam.order.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** State of a delivery run; it follows its order. */
public enum DeliveryStatus implements DbEnum {
    PENDING, ASSIGNED, PICKED_UP, DELIVERED, FAILED;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<DeliveryStatus> {
        public JpaConverter() {
            super(DeliveryStatus.class);
        }
    }
}
