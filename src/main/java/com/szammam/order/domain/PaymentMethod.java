package com.szammam.order.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** How an order is paid; this round takes only the on-pickup methods. */
public enum PaymentMethod implements DbEnum {
    ONLINE_BLIK, ONLINE_CARD, ONLINE_TRANSFER, CASH_ON_PICKUP, CARD_ON_PICKUP;

    /** Paid to the vendor when the order is handed over. */
    public boolean isOnPickup() {
        return this == CASH_ON_PICKUP || this == CARD_ON_PICKUP;
    }

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<PaymentMethod> {
        public JpaConverter() {
            super(PaymentMethod.class);
        }
    }
}
