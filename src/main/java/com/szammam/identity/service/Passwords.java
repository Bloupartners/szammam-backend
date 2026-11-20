package com.szammam.identity.service;

import java.nio.charset.StandardCharsets;

import com.szammam.common.web.ApiException;

/** Password policy for partners-panel accounts: 10 to 72 bytes (bcrypt ignores anything past 72 bytes). */
public final class Passwords {

    public static final int MIN_LENGTH = 10;
    public static final int MAX_BYTES = 72;

    private Passwords() {
    }

    public static void validate(String password) {
        if (password == null || password.length() < MIN_LENGTH
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES || password.isBlank()) {
            throw ApiException.badRequest("weak_password",
                    "Password must be at least " + MIN_LENGTH + " characters and at most " + MAX_BYTES + " bytes");
        }
    }
}
