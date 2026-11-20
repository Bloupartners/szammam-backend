package com.szammam.vendor.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

/** Plain rules of the vendor domain, without Spring. */
class VendorDomainRulesTest {

    /** Monday 11:00-15:00, valid 2026-12-01 .. 2026-12-31. */
    private static VendorSchedule existing() {
        VendorSchedule schedule = new VendorSchedule(UUID.randomUUID());
        schedule.setWeekday((short) 1);
        schedule.setStartTime(LocalTime.of(11, 0));
        schedule.setEndTime(LocalTime.of(15, 0));
        schedule.setValidFrom(LocalDate.of(2026, 12, 1));
        schedule.setValidTo(LocalDate.of(2026, 12, 31));
        return schedule;
    }

    private static LocalDate date(String value) {
        return value == null || value.isBlank() ? null : LocalDate.parse(value);
    }

    @ParameterizedTest(name = "day {0} {1}-{2} {3}..{4} overlaps: {5}")
    @CsvSource({
            "1, 12:00, 13:00, , , true",    // inside, open-ended dates
            "1, 10:00, 11:00, , , false",   // ends when the other starts
            "1, 15:00, 16:00, , , false",   // starts when the other ends
            "1, 08:00, 10:00, , , false",   // well before
            "1, 16:00, 18:00, , , false",   // well after
            "1, 10:00, 16:00, , , true",    // covers it
            "2, 12:00, 13:00, , , false",   // another weekday
            "1, 12:00, 13:00, 2027-01-01, , false",   // starts after the other's validity
            "1, 12:00, 13:00, , 2026-11-30, false",   // ends before the other's validity
            "1, 12:00, 13:00, 2026-12-31, , true",    // first day = other's last day
            "1, 12:00, 13:00, , 2026-12-01, true",    // last day = other's first day
    })
    void overlapNeedsTheSameWeekdayOverlappingTimesAndOverlappingDates(int weekday, String start, String end,
            String from, String to, boolean expected) {
        assertThat(existing().overlaps((short) weekday, LocalTime.parse(start), LocalTime.parse(end), date(from),
                date(to))).isEqualTo(expected);
    }

    @Test
    void anOpenEndedEntryOverlapsEveryPeriod() {
        VendorSchedule always = existing();
        always.setValidFrom(null);
        always.setValidTo(null);
        assertThat(always.overlaps((short) 1, LocalTime.of(12, 0), LocalTime.of(13, 0), LocalDate.of(2030, 1, 1),
                LocalDate.of(2030, 1, 2))).isTrue();
    }

    @Test
    void statusTransitionsFollowTheMatrix() {
        assertThat(VendorStatus.PENDING_REVIEW.adminMayChangeTo(VendorStatus.ACTIVE)).isTrue();
        assertThat(VendorStatus.PENDING_REVIEW.adminMayChangeTo(VendorStatus.PAUSED)).isFalse();
        assertThat(VendorStatus.SUSPENDED.adminMayChangeTo(VendorStatus.PAUSED)).isFalse();
        assertThat(VendorStatus.CLOSED.adminMayChangeTo(VendorStatus.ACTIVE)).isFalse();
        assertThat(VendorStatus.ACTIVE.vendorMayChangeTo(VendorStatus.PAUSED)).isTrue();
        assertThat(VendorStatus.PAUSED.vendorMayChangeTo(VendorStatus.ACTIVE)).isTrue();
        assertThat(VendorStatus.SUSPENDED.vendorMayChangeTo(VendorStatus.ACTIVE)).isFalse();
        assertThat(VendorStatus.PENDING_REVIEW.vendorMayChangeTo(VendorStatus.ACTIVE)).isFalse();
    }
}
