package com.szammam.order.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** Life cycle of an order (docs/access-matrix.md, "Orders"). */
public enum OrderStatus implements DbEnum {
    PENDING, ACCEPTED, REJECTED, PREPARING, READY, OUT_FOR_DELIVERY, COMPLETED, CANCELLED, NO_SHOW;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<OrderStatus> {
        public JpaConverter() {
            super(OrderStatus.class);
        }
    }
}
