package com.szammam.common.persistence;

import java.util.Locale;

/**
 * Enum stored in the database as its lowercase name (e.g. {@code PHONE_VERIFICATION -> phone_verification}),
 * matching the enum values in the data model.
 */
public interface DbEnum {

    default String dbValue() {
        return ((Enum<?>) this).name().toLowerCase(Locale.ROOT);
    }
}
