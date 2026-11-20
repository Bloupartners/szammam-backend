package com.szammam.order.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** Payment state of an order or a payment attempt. */
public enum PaymentStatus implements DbEnum {
    UNPAID, PENDING, PAID, FAILED, REFUNDED, PARTIALLY_REFUNDED;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<PaymentStatus> {
        public JpaConverter() {
            super(PaymentStatus.class);
        }
    }
}
