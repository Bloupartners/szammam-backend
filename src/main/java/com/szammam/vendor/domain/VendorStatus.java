package com.szammam.vendor.domain;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/**
 * Life cycle of a vendor (docs/access-matrix.md, "Status rules"). Customers see only {@link #ACTIVE} vendors;
 * {@link #CLOSED} is final.
 */
public enum VendorStatus implements DbEnum {
    PENDING_REVIEW, ACTIVE, PAUSED, SUSPENDED, CLOSED;

    /** What an ADMIN may change a vendor to, from each status. */
    private static final Map<VendorStatus, Set<VendorStatus>> BY_ADMIN = Map.of(
            PENDING_REVIEW, EnumSet.of(ACTIVE, CLOSED),
            ACTIVE, EnumSet.of(PAUSED, SUSPENDED, CLOSED),
            PAUSED, EnumSet.of(ACTIVE, SUSPENDED, CLOSED),
            SUSPENDED, EnumSet.of(ACTIVE, CLOSED),
            CLOSED, EnumSet.noneOf(VendorStatus.class));

    /** What a vendor may change their own business to: pause and resume only. */
    private static final Map<VendorStatus, Set<VendorStatus>> BY_VENDOR = Map.of(
            ACTIVE, EnumSet.of(PAUSED),
            PAUSED, EnumSet.of(ACTIVE));

    public boolean adminMayChangeTo(VendorStatus target) {
        return BY_ADMIN.get(this).contains(target);
    }

    public boolean vendorMayChangeTo(VendorStatus target) {
        return BY_VENDOR.getOrDefault(this, Set.of()).contains(target);
    }

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<VendorStatus> {
        public JpaConverter() {
            super(VendorStatus.class);
        }
    }
}
