package com.karmakameleon.android.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
class AccountAgeTest {
    // Midnight UTC on the given day, in milliseconds.
    private fun day(
        year: Int,
        month: Int,
        dayOfMonth: Int,
    ): Long =
        Calendar
            .getInstance(TimeZone.getTimeZone("UTC"))
            .apply {
                clear()
                set(year, month - 1, dayOfMonth)
            }.timeInMillis

    private fun age(
        created: Long,
        now: Long,
    ) = formatAccountAge(created / 1000, now)

    @Test
    fun countsYearsOnceTheAnniversaryIsReached() {
        assertEquals("14 years", age(day(2012, 1, 5), day(2026, 1, 5)))
        assertEquals("13 years", age(day(2012, 1, 5), day(2026, 1, 4)))
        assertEquals("1 year", age(day(2025, 3, 1), day(2026, 3, 1)))
    }

    @Test
    fun countsMonthsUnderAYear() {
        assertEquals("11 months", age(day(2025, 3, 2), day(2026, 3, 1)))
        assertEquals("1 month", age(day(2026, 1, 31), day(2026, 3, 1)))
    }

    @Test
    fun countsDaysUnderAMonth() {
        // February has no 31st, so a month from Jan 31 isn't reached until March.
        assertEquals("28 days", age(day(2026, 1, 31), day(2026, 2, 28)))
        assertEquals("1 day", age(day(2026, 6, 14), day(2026, 6, 15)))
        assertEquals("0 days", age(day(2026, 6, 15), day(2026, 6, 15)))
    }

    @Test
    fun cakeDayIsTheDayInUtc() {
        // 05:24 UTC on Jan 5, 2012, which is still Jan 4 west of UTC.
        assertEquals("Jan 5, 2012", formatCakeDay(1325741068L))
    }
}
