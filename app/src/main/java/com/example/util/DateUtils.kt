package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object DateUtils {
    private val isoFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private val arabicMonths = arrayOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )

    private val arabicDays = arrayOf(
        "", "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"
    )

    fun todayKey(): String = synchronized(isoFormat) { isoFormat.format(Date()) }

    fun yesterdayKey(): String = shiftDate(todayKey(), -1)

    fun shiftDate(dateKey: String, deltaDays: Int): String {
        val cal = parseToCalendar(dateKey)
        cal.add(Calendar.DAY_OF_YEAR, deltaDays)
        return synchronized(isoFormat) { isoFormat.format(cal.time) }
    }

    fun isToday(dateKey: String): Boolean = dateKey == todayKey()

    fun isFuture(dateKey: String): Boolean = dateKey > todayKey()

    fun formatFriendlyArabicDate(dateKey: String): String {
        val today = todayKey()
        if (dateKey == today) return "النهاردة"
        if (dateKey == yesterdayKey()) return "امبارح"
        val cal = parseToCalendar(dateKey)
        val dayName = arabicDays.getOrElse(cal.get(Calendar.DAY_OF_WEEK)) { "" }
        val dayNum = cal.get(Calendar.DAY_OF_MONTH)
        val monthName = arabicMonths.getOrElse(cal.get(Calendar.MONTH)) { "" }
        return "$dayName $dayNum $monthName"
    }

    fun formatFullSubtitleDate(dateKey: String): String {
        val cal = parseToCalendar(dateKey)
        val dayNum = cal.get(Calendar.DAY_OF_MONTH)
        val monthName = arabicMonths.getOrElse(cal.get(Calendar.MONTH)) { "" }
        val year = cal.get(Calendar.YEAR)
        return "$dayNum $monthName $year"
    }

    private fun parseToCalendar(dateKey: String): Calendar {
        val cal = Calendar.getInstance()
        val parsed = synchronized(isoFormat) {
            runCatching { isoFormat.parse(dateKey) }.getOrNull()
        }
        if (parsed != null) {
            cal.time = parsed
        }
        return cal
    }
}
