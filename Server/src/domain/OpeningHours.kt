// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Restaurants are in Kitchener-Waterloo, so "now" means now there, wherever the server runs. */
val SERVICE_AREA_ZONE: ZoneId = ZoneId.of("America/Toronto")

/**
 * A restaurant's weekly hours, parsed from Google's display strings such as
 * `"Monday: 11:30 AM – 10:00 PM"`, `"Tuesday: 5:00 – 10:00 PM"` (one AM/PM for both times),
 * `"Friday: 7:00 – 10:00 AM, 11:30 AM – 2:00 AM"`, `"Open 24 hours"` and `"Closed"`.
 *
 * The week is stored as open intervals in minutes from Monday 00:00. A range that ends at or
 * before it starts runs past midnight into the next day. Touching intervals are merged, so a place
 * open until midnight and from midnight the next day counts as open straight through.
 */
class OpeningHours private constructor(
    /** Merged, sorted [start, end) minute intervals; ends may pass the end of the week. */
    private val intervals: List<LongRange>
) {
    companion object {
        private const val DAY = 24 * 60L
        private const val WEEK = 7 * DAY

        private val DAYS = DayOfWeek.entries.associateBy { it.getDisplayName(TextStyle.FULL, Locale.ENGLISH) }
        private val TIME = Regex("""^(\d{1,2})(?::(\d{2}))?\s*(AM|PM)?$""", RegexOption.IGNORE_CASE)

        /** Null when the hours are missing or in a form we don't recognize, so nothing is filtered on them. */
        fun parse(lines: List<String>?): OpeningHours? {
            if (lines.isNullOrEmpty()) return null
            val intervals = mutableListOf<LongRange>()
            for (raw in lines) {
                val line = raw.replace(' ', ' ').replace(' ', ' ').replace(' ', ' ').trim()
                val day = DAYS[line.substringBefore(':').trim()] ?: return null
                val dayStart = (day.value - 1) * DAY
                val text = line.substringAfter(':').trim()
                when {
                    text.equals("Closed", ignoreCase = true) -> Unit
                    text.equals("Open 24 hours", ignoreCase = true) -> intervals += dayStart until dayStart + DAY
                    else -> for (range in text.split(',')) {
                        val (start, end) = parseRange(range) ?: return null
                        intervals += (dayStart + start) until (dayStart + end)
                    }
                }
            }
            return OpeningHours(merge(intervals))
        }

        /** "11:30 AM – 2:00 PM" → minutes from midnight; the end is past 1440 when it's after midnight. */
        private fun parseRange(range: String): Pair<Long, Long>? {
            val parts = range.split('–', '-').map { it.trim() }
            if (parts.size != 2) return null
            val end = TIME.matchEntire(parts[1]) ?: return null
            val start = TIME.matchEntire(parts[0]) ?: return null
            val endPeriod = end.groupValues[3].ifEmpty { return null }
            // Google writes the period once when both times share it: "5:00 – 10:00 PM"
            val startMinutes = minutes(start, start.groupValues[3].ifEmpty { endPeriod }) ?: return null
            var endMinutes = minutes(end, endPeriod) ?: return null
            if (endMinutes <= startMinutes) endMinutes += DAY
            return startMinutes to endMinutes
        }

        private fun minutes(match: MatchResult, period: String): Long? {
            val hour = match.groupValues[1].toInt()
            val minute = match.groupValues[2].ifEmpty { "0" }.toInt()
            if (hour !in 1..12 || minute !in 0..59) return null
            val hour24 = (hour % 12) + if (period.equals("PM", ignoreCase = true)) 12 else 0
            return hour24 * 60L + minute
        }

        private fun merge(intervals: List<LongRange>): List<LongRange> {
            val merged = mutableListOf<LongRange>()
            intervals.sortedBy { it.first }.forEach { next ->
                val last = merged.lastOrNull()
                if (last != null && next.first <= last.last + 1) {
                    merged[merged.lastIndex] = last.first..maxOf(last.last, next.last)
                } else {
                    merged += next
                }
            }
            return merged
        }
    }

    sealed interface Status {
        /** [closesAt] is null when it's always open. */
        data class Open(val minutesLeft: Long?, val closesAt: LocalDateTime?) : Status
        /** [opensAt] is null when it never opens. */
        data class Closed(val opensAt: LocalDateTime?) : Status
    }

    fun statusAt(at: LocalDateTime): Status {
        if (intervals.any { it.last - it.first + 1 >= WEEK }) return Status.Open(null, null)
        val now = (at.dayOfWeek.value - 1) * DAY + at.hour * 60L + at.minute
        // Look at last week, this week and next week, so a Sunday-night range spills into Monday
        val timeline = (-1..1).flatMap { week -> intervals.map { (it.first + week * WEEK)..(it.last + week * WEEK) } }
        val weekStart = at.toLocalDate().minusDays(at.dayOfWeek.value - 1L).atStartOfDay()
        timeline.firstOrNull { now in it }?.let { open ->
            val closes = open.last + 1
            return Status.Open(closes - now, weekStart.plusMinutes(closes))
        }
        val opens = timeline.filter { it.first > now }.minOfOrNull { it.first }
        return Status.Closed(opens?.let(weekStart::plusMinutes))
    }

    /** Short text for the card, e.g. "Open until 10 PM", "Closes soon, at 9:30 PM", "Closed now, opens 11 AM". */
    fun noteAt(at: LocalDateTime, closingSoonMinutes: Long): String =
        when (val status = statusAt(at)) {
            is Status.Open -> when {
                status.closesAt == null -> "Open 24 hours"
                status.minutesLeft!! <= closingSoonMinutes -> "Closes soon, at ${time(status.closesAt.toLocalTime())}"
                // Past midnight (but not exactly midnight) and before morning
                status.closesAt.toLocalDate() != at.toLocalDate() &&
                    status.closesAt.toLocalTime() > LocalTime.MIDNIGHT && status.closesAt.hour < 6 ->
                    "Open late, until ${time(status.closesAt.toLocalTime())}"
                status.closesAt.toLocalDate() != at.toLocalDate() && status.closesAt.toLocalTime() != LocalTime.MIDNIGHT ->
                    "Open until ${day(status.closesAt)} ${time(status.closesAt.toLocalTime())}"
                else -> "Open until ${time(status.closesAt.toLocalTime())}"
            }
            is Status.Closed -> when {
                status.opensAt == null -> "Closed"
                status.opensAt.toLocalDate() == at.toLocalDate() -> "Closed now, opens ${time(status.opensAt.toLocalTime())}"
                else -> "Closed now, opens ${day(status.opensAt)} ${time(status.opensAt.toLocalTime())}"
            }
        }

    private fun time(t: LocalTime): String {
        val hour = if (t.hour % 12 == 0) 12 else t.hour % 12
        val minutes = if (t.minute == 0) "" else ":%02d".format(t.minute)
        return "$hour$minutes ${if (t.hour < 12) "AM" else "PM"}"
    }

    private fun day(at: LocalDateTime) = at.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
}
