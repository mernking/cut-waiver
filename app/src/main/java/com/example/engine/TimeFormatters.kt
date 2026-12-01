package com.example.engine

import java.util.Locale

fun formatTimecode(ms: Long, fps: Int = 30): String {
    val safeMs = ms.coerceAtLeast(0L)
    val totalSeconds = safeMs / 1000L
    val minutes = (totalSeconds / 60L).toInt()
    val seconds = (totalSeconds % 60L).toInt()
    val frames = (((safeMs % 1000L) * fps) / 1000L).toInt().coerceIn(0, fps - 1)
    return String.format(Locale.US, "%02d:%02d:%02d", minutes, seconds, frames)
}

fun formatRulerTime(ms: Long): String {
    val safeMs = ms.coerceAtLeast(0L)
    val totalSeconds = safeMs / 1000L
    val minutes = (totalSeconds / 60L).toInt()
    val seconds = (totalSeconds % 60L).toInt()
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

fun formatDurationShort(ms: Long): String {
    val safeMs = ms.coerceAtLeast(0L)
    val secs = safeMs / 1000.0
    return if (secs < 60.0) {
        String.format(Locale.US, "%.1fs", secs)
    } else {
        val m = (safeMs / 60000L).toInt()
        val s = ((safeMs % 60000L) / 1000L).toInt()
        String.format(Locale.US, "%d:%02d", m, s)
    }
}

fun formatBytesHuman(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}

fun estimateExportSizeBytes(durationMs: Long, bitrateMbps: Int): Long {
    val seconds = (durationMs / 1000.0).coerceAtLeast(1.0)
    val bytesPerSec = (bitrateMbps * 1_000_000.0) / 8.0
    return (seconds * bytesPerSec).toLong()
}
