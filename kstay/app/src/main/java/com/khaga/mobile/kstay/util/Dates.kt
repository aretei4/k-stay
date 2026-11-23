package com.khaga.mobile.kstay.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Dates are epoch days so that sorting, the overlap rule and night counts are
 * plain integer maths. Times (arrival, payment, backup) stay epoch millis.
 */
object Dates {

    private val INDIA = Locale.Builder().setLanguage("en").setRegion("IN").build()

    private val dayMonth = DateTimeFormatter.ofPattern("d MMM", INDIA)
    private val dayMonthYear = DateTimeFormatter.ofPattern("d MMM yyyy", INDIA)
    private val fullDate = DateTimeFormatter.ofPattern("EEE, d MMM", INDIA)
    private val weekday = DateTimeFormatter.ofPattern("EEE", INDIA)
    private val clock = DateTimeFormatter.ofPattern("h:mm a", INDIA)
    private val stamp = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", INDIA)
    private val fileStamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm", INDIA)
    private val isoDate = DateTimeFormatter.ISO_LOCAL_DATE

    /** The local calendar day a timestamp falls on. */
    fun localDay(millis: Long): Long =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

    fun today(): Long = LocalDate.now().toEpochDay()

    fun now(): Long = System.currentTimeMillis()

    fun date(epochDay: Long): LocalDate = LocalDate.ofEpochDay(epochDay)

    fun epochDay(date: LocalDate): Long = date.toEpochDay()

    /** Midnight of [epochDay] in millis — what a date picker wants. */
    fun epochDayToMillis(epochDay: Long): Long =
        LocalDate.ofEpochDay(epochDay).atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()

    /** A date picker hands back UTC midnight millis. */
    fun millisToEpochDay(millis: Long): Long =
        Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate().toEpochDay()

    fun nights(checkIn: Long, checkOut: Long): Int = (checkOut - checkIn).toInt().coerceAtLeast(0)

    fun dayMonth(epochDay: Long): String = date(epochDay).format(dayMonth)

    fun dayMonthYear(epochDay: Long): String = date(epochDay).format(dayMonthYear)

    fun full(epochDay: Long): String = date(epochDay).format(fullDate)

    fun weekday(epochDay: Long): String = date(epochDay).format(weekday)

    fun dayOfMonth(epochDay: Long): String = date(epochDay).dayOfMonth.toString()

    fun isoDate(epochDay: Long): String = date(epochDay).format(isoDate)

    fun range(checkIn: Long, checkOut: Long): String =
        "${dayMonth(checkIn)} – ${dayMonth(checkOut)}"

    fun time(millis: Long): String =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(clock)

    fun timestamp(millis: Long): String =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(stamp)

    fun fileStamp(millis: Long): String =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(fileStamp)

    /** "Today", "Tomorrow", "Yesterday" or "Sun, 22 Nov" — used as list headers. */
    fun relativeDay(epochDay: Long): String = when (epochDay - today()) {
        0L -> "Today · ${dayMonth(epochDay)}"
        1L -> "Tomorrow · ${dayMonth(epochDay)}"
        -1L -> "Yesterday · ${dayMonth(epochDay)}"
        else -> full(epochDay)
    }
}
