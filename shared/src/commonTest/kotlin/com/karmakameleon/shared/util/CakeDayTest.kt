package com.karmakameleon.shared.util

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class CakeDayTest {
    private fun seconds(time: String): Long = Instant.parse(time).epochSeconds

    private fun millis(time: String): Long = Instant.parse(time).toEpochMilliseconds()

    private val created = seconds("2015-12-07T10:00:00Z")

    @Test
    fun theAnniversaryIsACakeDay() {
        assertTrue(isCakeDay(created, millis("2026-12-07T00:00:00Z")))
        assertTrue(isCakeDay(created, millis("2026-12-07T23:59:59Z")))
        assertTrue(isCakeDay(created, millis("2016-12-07T12:00:00Z")))
    }

    @Test
    fun otherDaysAreNot() {
        assertFalse(isCakeDay(created, millis("2026-12-08T00:00:00Z")))
        assertFalse(isCakeDay(created, millis("2026-11-07T12:00:00Z")))
        assertFalse(isCakeDay(created, millis("2026-06-07T12:00:00Z")))
    }

    // Reddit counts days in UTC: it's already Dec 7 in Tokyo, but not yet in UTC.
    @Test
    fun daysAreCountedInUtc() {
        assertFalse(isCakeDay(created, millis("2026-12-07T08:59:59+09:00")))
        assertTrue(isCakeDay(created, millis("2026-12-07T09:00:00+09:00")))
    }

    @Test
    fun theDayTheAccountWasMadeIsNot() {
        assertFalse(isCakeDay(seconds("2026-12-07T01:00:00Z"), millis("2026-12-07T12:00:00Z")))
    }

    @Test
    fun leapDayAccounts_haveTheirCakeDayOnFeb28InOtherYears() {
        val leapDay = seconds("2016-02-29T12:00:00Z")

        assertTrue(isCakeDay(leapDay, millis("2027-02-28T12:00:00Z")))
        assertFalse(isCakeDay(leapDay, millis("2027-03-01T12:00:00Z")))
        assertTrue(isCakeDay(leapDay, millis("2028-02-29T12:00:00Z")))
        assertFalse(isCakeDay(leapDay, millis("2028-02-28T12:00:00Z")))
        // 2100 isn't a leap year.
        assertTrue(isCakeDay(leapDay, millis("2100-02-28T12:00:00Z")))
    }

    @Test
    fun feb28Accounts_keepFeb28InLeapYears() {
        val feb28 = seconds("2015-02-28T12:00:00Z")

        assertTrue(isCakeDay(feb28, millis("2028-02-28T12:00:00Z")))
        assertFalse(isCakeDay(feb28, millis("2028-02-29T12:00:00Z")))
    }

    @Test
    fun yearBoundaries() {
        assertTrue(isCakeDay(seconds("2010-12-31T23:59:59Z"), millis("2026-12-31T00:00:00Z")))
        assertTrue(isCakeDay(seconds("2010-01-01T00:00:00Z"), millis("2027-01-01T00:00:00Z")))
        assertTrue(isCakeDay(0, millis("2000-01-01T00:00:00Z")))
    }
}
