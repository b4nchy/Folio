package app.folio.viewer.util

import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun formatSize(bytes: Long): String {
    if (bytes < 0) return ""
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.getDefault(), "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.getDefault(), if (mb < 10) "%.1f MB" else "%.0f MB", mb)
    return String.format(Locale.getDefault(), "%.1f GB", mb / 1024.0)
}

/** "3:42 PM", "Yesterday", "Mon", "12 Mar", "12 Mar 2024". */
fun formatShortDate(millis: Long, now: Long = System.currentTimeMillis()): String {
    if (millis <= 0) return ""
    val then = Calendar.getInstance().apply { timeInMillis = millis }
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val days = daysBetween(then, today)
    return when {
        days == 0 -> DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))
        days == 1 -> "Yesterday"
        days in 2..6 -> java.text.SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(millis))
        then.get(Calendar.YEAR) == today.get(Calendar.YEAR) ->
            java.text.SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(millis))
        else -> java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(millis))
    }
}

fun formatLongDate(millis: Long): String =
    if (millis <= 0) "Unknown" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

/** Section header for the file list. */
fun dateBucket(millis: Long, now: Long = System.currentTimeMillis()): String {
    if (millis <= 0) return "Older"
    val then = Calendar.getInstance().apply { timeInMillis = millis }
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val days = daysBetween(then, today)
    return when {
        days <= 0 -> "Today"
        days == 1 -> "Yesterday"
        days < 7 -> "This week"
        days < 31 -> "This month"
        then.get(Calendar.YEAR) == today.get(Calendar.YEAR) -> "Earlier this year"
        else -> then.get(Calendar.YEAR).toString()
    }
}

private fun daysBetween(a: Calendar, b: Calendar): Int {
    fun startOfDay(c: Calendar) = (c.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    return ((startOfDay(b) - startOfDay(a)) / 86_400_000L).toInt()
}
