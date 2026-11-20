package com.szammam.identity.service;

import java.util.regex.Pattern;

import com.szammam.common.web.ApiException;

/** Phone numbers are stored in E.164 ({@code +48500000101}), matching szammam-db's {@code phone_e164} domain. */
public final class PhoneNumbers {

    private static final Pattern E164 = Pattern.compile("^\\+[1-9][0-9]{6,14}$");
    private static final Pattern SEPARATORS = Pattern.compile("[\\s\\-().]");

    private PhoneNumbers() {
    }

    /** Removes spaces, dashes, dots and brackets; rejects anything that is then not E.164. */
    public static String normalize(String input) {
        String phone = input == null ? "" : SEPARATORS.matcher(input).replaceAll("");
        if (!E164.matcher(phone).matches()) {
            throw ApiException.badRequest("invalid_phone", "Phone number must be in international format, e.g. +48500000000");
        }
        return phone;
    }
}
