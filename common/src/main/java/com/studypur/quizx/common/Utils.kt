package com.studypur.quizx.common

import com.studypur.quizx.config.PaymentConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Pure formatting helpers. No state, no dependencies on Android Context — fine
 * to call from previews and unit tests.
 */
object Utils {

    /** Format an INR amount as `₹1,234` (no decimals when whole). */
    fun formatRupees(amount: Double): String {
        val whole = amount % 1.0 == 0.0
        return if (whole) {
            "${PaymentConfig.CURRENCY_SYMBOL}${"%,.0f".format(amount)}"
        } else {
            "${PaymentConfig.CURRENCY_SYMBOL}${"%,.2f".format(amount)}"
        }
    }

    /** Short timestamp like `Mar 14, 2:35 PM`. */
    fun formatDateTime(epochMillis: Long): String {
        if (epochMillis <= 0L) return ""
        val sdf = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
        return sdf.format(Date(epochMillis))
    }

    /** ISO date `YYYY-MM-DD`, used as analytics-friendly day keys. */
    fun formatIsoDate(epochMillis: Long): String {
        if (epochMillis <= 0L) return ""
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date(epochMillis))
    }

    /** Coarse "2h ago" / "3d ago" for activity timelines. */
    fun relativeTime(epochMillis: Long, now: Long = System.currentTimeMillis()): String {
        if (epochMillis <= 0L) return ""
        val diff = now - epochMillis
        if (diff < 0) return "in the future"
        val mins = TimeUnit.MILLISECONDS.toMinutes(diff)
        if (mins < 1) return "just now"
        if (mins < 60) return "${mins}m ago"
        val hours = TimeUnit.MILLISECONDS.toHours(diff)
        if (hours < 24) return "${hours}h ago"
        val days = TimeUnit.MILLISECONDS.toDays(diff)
        if (days < 30) return "${days}d ago"
        val months = days / 30
        if (months < 12) return "${months}mo ago"
        return "${months / 12}y ago"
    }

    /** mm:ss formatter for timers (battles, live, take-quiz). */
    fun formatMmSs(totalSeconds: Int): String {
        val s = totalSeconds.coerceAtLeast(0)
        return "%02d:%02d".format(s / 60, s % 60)
    }

    /** Truncate a long string with an ellipsis, never breaking inside whitespace. */
    fun truncate(text: String, maxLen: Int): String {
        if (text.length <= maxLen) return text
        val cut = text.take(maxLen).substringBeforeLast(' ', text.take(maxLen))
        return "$cut…"
    }
}
