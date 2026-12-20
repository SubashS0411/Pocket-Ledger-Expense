package com.example.domain

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class YearMonthKey(val year: Int, val month: Int) { // month: 1..12
    fun previousMonth(): YearMonthKey =
        if (month == 1) YearMonthKey(year - 1, 12) else YearMonthKey(year, month - 1)

    fun nextMonth(): YearMonthKey =
        if (month == 12) YearMonthKey(year + 1, 1) else YearMonthKey(year, month + 1)

    fun displayLabel(locale: Locale = Locale("en", "IN")): String {
        val cal = Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return SimpleDateFormat("MMMM yyyy", locale).format(cal.time)
    }

    fun shortLabel(locale: Locale = Locale("en", "IN")): String {
        val cal = Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return SimpleDateFormat("MMM yyyy", locale).format(cal.time)
    }
}

data class DayKey(val year: Int, val month: Int, val day: Int) : Comparable<DayKey> {
    override fun compareTo(other: DayKey): Int {
        val y = year.compareTo(other.year)
        if (y != 0) return y
        val m = month.compareTo(other.month)
        if (m != 0) return m
        return day.compareTo(other.day)
    }
}

/**
 * API 24-safe local timezone date & time boundary utilities built on java.util.Calendar.
 */
object DateTimeUtils {

    private val defaultLocale = Locale("en", "IN")

    fun currentTimeZoneId(): String = TimeZone.getDefault().id

    fun toCalendar(epochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): Calendar =
        Calendar.getInstance(timeZone).apply {
            timeInMillis = epochMillis
        }

    fun dayKeyOf(epochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): DayKey {
        val cal = toCalendar(epochMillis, timeZone)
        return DayKey(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun yearMonthOf(epochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): YearMonthKey {
        val cal = toCalendar(epochMillis, timeZone)
        return YearMonthKey(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1
        )
    }

    fun startOfDayMillis(dayKey: DayKey, timeZone: TimeZone = TimeZone.getDefault()): Long {
        return Calendar.getInstance(timeZone).apply {
            clear()
            set(Calendar.YEAR, dayKey.year)
            set(Calendar.MONTH, dayKey.month - 1)
            set(Calendar.DAY_OF_MONTH, dayKey.day)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun startOfDayMillis(epochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): Long =
        startOfDayMillis(dayKeyOf(epochMillis, timeZone), timeZone)

    fun endOfDayExclusiveMillis(dayKey: DayKey, timeZone: TimeZone = TimeZone.getDefault()): Long {
        return Calendar.getInstance(timeZone).apply {
            timeInMillis = startOfDayMillis(dayKey, timeZone)
            add(Calendar.DAY_OF_MONTH, 1)
        }.timeInMillis
    }

    /**
     * Week runs Monday 00:00:00.000 through next Monday 00:00:00.000 (exclusive) in the given timezone.
     */
    fun weekRangeMillis(referenceEpochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = startOfDayMillis(referenceEpochMillis, timeZone)
            val dow = get(Calendar.DAY_OF_WEEK)
            val offsetFromMonday = when (dow) {
                Calendar.MONDAY -> 0
                Calendar.TUESDAY -> 1
                Calendar.WEDNESDAY -> 2
                Calendar.THURSDAY -> 3
                Calendar.FRIDAY -> 4
                Calendar.SATURDAY -> 5
                Calendar.SUNDAY -> 6
                else -> 0
            }
            add(Calendar.DAY_OF_MONTH, -offsetFromMonday)
        }
        val start = cal.timeInMillis
        cal.add(Calendar.DAY_OF_MONTH, 7)
        val end = cal.timeInMillis
        return start to end
    }

    fun monthRangeMillis(yearMonth: YearMonthKey, timeZone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val cal = Calendar.getInstance(timeZone).apply {
            clear()
            set(Calendar.YEAR, yearMonth.year)
            set(Calendar.MONTH, yearMonth.month - 1)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        cal.add(Calendar.MONTH, 1)
        val end = cal.timeInMillis
        return start to end
    }

    fun daysInMonth(yearMonth: YearMonthKey): Int {
        return Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, yearMonth.year)
            set(Calendar.MONTH, yearMonth.month - 1)
            set(Calendar.DAY_OF_MONTH, 1)
        }.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    fun combineDateAndTime(
        dateMillis: Long,
        hourOfDay: Int,
        minute: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val dayKey = dayKeyOf(dateMillis, timeZone)
        return Calendar.getInstance(timeZone).apply {
            clear()
            set(Calendar.YEAR, dayKey.year)
            set(Calendar.MONTH, dayKey.month - 1)
            set(Calendar.DAY_OF_MONTH, dayKey.day)
            set(Calendar.HOUR_OF_DAY, hourOfDay.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun isValidTimestamp(epochMillis: Long): Boolean {
        // Accept reasonable historical/current ledger range: year 2000 to year 2100.
        return epochMillis in 946684800000L..4102444800000L
    }

    fun formatDate(epochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        return SimpleDateFormat("dd MMM yyyy", defaultLocale).apply {
            this.timeZone = timeZone
        }.format(Date(epochMillis))
    }

    fun formatShortDate(epochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        return SimpleDateFormat("dd MMM", defaultLocale).apply {
            this.timeZone = timeZone
        }.format(Date(epochMillis))
    }

    fun formatDayHeader(dayKey: DayKey, nowMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        val today = dayKeyOf(nowMillis, timeZone)
        val yesterdayMillis = Calendar.getInstance(timeZone).apply {
            timeInMillis = startOfDayMillis(nowMillis, timeZone)
            add(Calendar.DAY_OF_MONTH, -1)
        }.timeInMillis
        val yesterday = dayKeyOf(yesterdayMillis, timeZone)
        val dateText = formatDate(startOfDayMillis(dayKey, timeZone), timeZone)
        return when (dayKey) {
            today -> "Today · $dateText"
            yesterday -> "Yesterday · $dateText"
            else -> {
                val dow = SimpleDateFormat("EEE", defaultLocale).apply {
                    this.timeZone = timeZone
                }.format(Date(startOfDayMillis(dayKey, timeZone)))
                "$dow · $dateText"
            }
        }
    }

    fun formatTime(epochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        return SimpleDateFormat("h:mm a", defaultLocale).apply {
            this.timeZone = timeZone
        }.format(Date(epochMillis))
    }

    fun formatDateTimeIso(epochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
            this.timeZone = timeZone
        }.format(Date(epochMillis))
    }

    fun formatDayOfWeekShort(epochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        return SimpleDateFormat("EEE", defaultLocale).apply {
            this.timeZone = timeZone
        }.format(Date(epochMillis))
    }
}
