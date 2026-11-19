package com.szammam;

import java.util.concurrent.ThreadLocalRandom;

/** Helpers for unique test data, so tests sharing one database never collide. */
public final class TestData {

    private TestData() {
    }

    public static String phone() {
        return "+48" + ThreadLocalRandom.current().nextLong(100_000_000L, 999_999_999L);
    }

    public static String email() {
        return "user" + ThreadLocalRandom.current().nextLong(1_000_000_000L) + "@example.com";
    }
}
