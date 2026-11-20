package com.szammam.vendor.domain;

import com.szammam.common.persistence.DbEnum;
import com.szammam.common.persistence.DbEnumConverter;

import jakarta.persistence.Converter;

/** What a vendor sells from or delivers with. */
public enum VehicleType implements DbEnum {
    CART, BIKE, CAR, VAN, FOOD_TRUCK;

    @Converter(autoApply = true)
    public static class JpaConverter extends DbEnumConverter<VehicleType> {
        public JpaConverter() {
            super(VehicleType.class);
        }
    }
}
