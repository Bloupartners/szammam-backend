package com.szammam.catalog.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** Life cycle of an offer. SOLD_OUT and EXPIRED are also derived on read (see Offer#effectiveStatus). */
public enum OfferStatus implements DbEnum {
    DRAFT, ACTIVE, SOLD_OUT, EXPIRED, CANCELLED;

    /** No change at all is allowed any more. */
    public boolean isClosed() {
        return this == SOLD_OUT || this == EXPIRED || this == CANCELLED;
    }

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<OfferStatus> {
        public JpaConverter() {
            super(OfferStatus.class);
        }
    }
}
