package dev.relay.wirelessadb.ui.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TimeFormatters {

    fun formatDurationSeconds(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return when {
            hours > 0 -> String.format(Locale.US, "%dh %02dm %02ds", hours, minutes, seconds)
            minutes > 0 -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
            else -> String.format(Locale.US, "%ds", seconds)
        }
    }

    fun formatTimestamp(millis: Long?, nowMillis: Long = System.currentTimeMillis()): String {
        if (millis == null || millis <= 0L) return "Never"
        val diffSeconds = ((nowMillis - millis) / 1_000L).coerceAtLeast(0L)
        return when {
            diffSeconds < 10 -> "Just now"
            diffSeconds < 60 -> "${diffSeconds}s ago"
            diffSeconds < 3600 -> "${diffSeconds / 60}m ago"
            diffSeconds < 86400 -> {
                val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                "Today at ${fmt.format(Date(millis))}"
            }
            else -> {
                val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
                fmt.format(Date(millis))
            }
        }
    }
}
