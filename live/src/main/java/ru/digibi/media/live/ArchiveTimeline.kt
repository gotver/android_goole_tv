package ru.digibi.media.live

import java.util.Date

private const val ARCHIVE_HOUR_MS = 3_600_000L
private val hourlyFilename = Regex("(\\d{8}-\\d{2})\\.mpg(?=[?#]|$)")

internal class ArchiveTimeline(programme: Programme, nowSeconds: Long) {
    internal data class Segment(val url: String, val fileOffsetMs: Long, val durationMs: Long)
    internal data class Position(val fileIndex: Int, val positionMs: Long)

    val durationMs = ((minOf(programme.endsAt, nowSeconds) - programme.startsAt) * 1000)
        .coerceIn(1_000, 86_400_000)

    val segments: List<Segment> = buildList {
        val firstOffset = programme.archiveOffset.coerceIn(0, 3599) * 1000L
        val match = hourlyFilename.find(programme.archiveUrl)
        val format = wallClockFormat("yyyyMMdd-HH")
        val firstHour = match?.let { runCatching { format.parse(it.groupValues[1])?.time }.getOrNull() }
        if (match == null || firstHour == null) {
            add(Segment(programme.archiveUrl, firstOffset, durationMs))
            return@buildList
        }

        var remaining = durationMs
        var offset = firstOffset
        while (remaining > 0) {
            val filename = format.format(Date(firstHour + size * ARCHIVE_HOUR_MS)) + ".mpg"
            val length = minOf(remaining, ARCHIVE_HOUR_MS - offset)
            add(Segment(programme.archiveUrl.replaceRange(match.range, filename), offset, length))
            remaining -= length
            offset = 0
        }
    }

    private val segmentStarts = segments.runningFold(0L) { start, file -> start + file.durationMs }

    fun elapsed(fileIndex: Int, positionMs: Long): Long =
        (segmentStarts.getOrElse(fileIndex) { 0L } + positionMs).coerceIn(0, durationMs)

    fun locate(elapsedMs: Long): Position {
        val clamped = elapsedMs.coerceIn(0, durationMs - 1)
        val fileIndex = segmentStarts.indexOfLast { it <= clamped }
        return Position(fileIndex, clamped - segmentStarts[fileIndex])
    }
}
