package com.szammam.order.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** Whether the customer picks the order up or gets it delivered. */
public enum FulfillmentType implements DbEnum {
    PICKUP, DELIVERY;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<FulfillmentType> {
        public JpaConverter() {
            super(FulfillmentType.class);
        }
    }
}
