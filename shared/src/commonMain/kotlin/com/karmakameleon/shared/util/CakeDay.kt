package com.karmakameleon.shared.util

private const val MILLIS_PER_DAY = 24 * 60 * 60 * 1000L
private const val SECONDS_PER_DAY = 24 * 60 * 60L
private const val FEBRUARY = 2
private const val LEAP_DAY = 29

// A year is a leap year every 4 years, except every 100 years, except every 400 years.
private const val LEAP_CYCLE = 4
private const val CENTURY = 100
private const val LEAP_CENTURY_CYCLE = 400

/**
 * Whether it's the cake day, the anniversary of the day it was made, of an account made at [createdUtcSeconds]. Reddit
 * counts days in UTC, so this does too. The day the account was made isn't one. An account made on Feb 29 has its cake
 * day on Feb 28 in years without a Feb 29.
 */
fun isCakeDay(
    createdUtcSeconds: Long,
    nowMillis: Long,
): Boolean {
    val created = civilDate(createdUtcSeconds.floorDiv(SECONDS_PER_DAY))
    val today = civilDate(nowMillis.floorDiv(MILLIS_PER_DAY))
    if (today.year <= created.year) return false
    val isLeapDay = created.month == FEBRUARY && created.day == LEAP_DAY
    val day = if (isLeapDay && !isLeapYear(today.year)) LEAP_DAY - 1 else created.day
    return today.month == created.month && today.day == day
}

private data class CivilDate(
    val year: Long,
    val month: Int,
    val day: Int,
)

private fun isLeapYear(year: Long): Boolean = year % LEAP_CYCLE == 0L && (year % CENTURY != 0L || year % LEAP_CENTURY_CYCLE == 0L)

// The calendar date of a day counted from 1970-01-01, by Howard Hinnant's civil_from_days. The JVM's date classes would
// do this, but they need API 26 (the app supports 24), and shared code can't use them.
@Suppress("MagicNumber") // The algorithm's constants: days per era, per 4 and 100 years, and month lengths from March.
private fun civilDate(epochDay: Long): CivilDate {
    val shifted = epochDay + 719_468
    val era = shifted.floorDiv(146_097L)
    val dayOfEra = shifted - era * 146_097
    val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
    val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val monthFromMarch = (5 * dayOfYear + 2) / 153
    val day = (dayOfYear - (153 * monthFromMarch + 2) / 5 + 1).toInt()
    val month = (if (monthFromMarch < 10) monthFromMarch + 3 else monthFromMarch - 9).toInt()
    val year = yearOfEra + era * 400 + if (month <= 2) 1 else 0
    return CivilDate(year, month, day)
}
