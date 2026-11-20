package com.szammam.analytics.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** Where a payout to a vendor stands. */
public enum PayoutStatus implements DbEnum {
    PENDING, PROCESSING, PAID, FAILED;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<PayoutStatus> {
        public JpaConverter() {
            super(PayoutStatus.class);
        }
    }
}
