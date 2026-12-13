package dev.deadsober.core.data.hours

import dev.deadsober.core.model.OpeningHoursEvaluator
import dev.deadsober.core.model.OpeningStatus
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.LinkedHashMap

/**
 * Offline evaluator for a practical subset of OSM `opening_hours`.
 * Unparseable input returns [OpeningStatus.UNKNOWN] and never throws.
 * [zoneId] decides the local weekday and minute. [clock] is the time source for [evaluateNow].
 */
class OsmOpeningHoursEvaluator(
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    private val clock: Clock = Clock.system(zoneId),
) : OpeningHoursEvaluator {

    fun evaluateNow(openingHoursRaw: String?): OpeningStatus = evaluate(openingHoursRaw, clock.millis())

    override fun evaluate(openingHoursRaw: String?, epochMillis: Long): OpeningStatus {
        return evaluate(openingHoursRaw, epochMillis, zoneId)
    }

    fun evaluate(openingHoursRaw: String?, epochMillis: Long, zone: ZoneId): OpeningStatus {
        if (openingHoursRaw.isNullOrBlank()) return OpeningStatus.UNKNOWN
        return try {
            val rules = compile(openingHoursRaw.trim()) ?: return OpeningStatus.UNKNOWN
            val zoned = Instant.ofEpochMilli(epochMillis).atZone(zone)
            val day = zoned.dayOfWeek.value - 1
            val minute = zoned.hour * 60 + zoned.minute
            resolve(rules, day, minute)
        } catch (_: Exception) {
            OpeningStatus.UNKNOWN
        }
    }

    private fun resolve(rules: List<Rule>, day: Int, minute: Int): OpeningStatus {
        val until = minutesUntilClose(effectiveSchedule(rules), day, minute) ?: return OpeningStatus.CLOSED
        if (until <= CLOSING_SOON_MINUTES) return OpeningStatus.CLOSING_SOON
        return OpeningStatus.OPEN
    }

    private fun effectiveSchedule(rules: List<Rule>): List<List<TimeRange>> {
        val days = Array(7) { emptyList<TimeRange>() }
        for (rule in rules) {
            val windows = when {
                rule.off -> emptyList()
                rule.always -> listOf(TimeRange(0, MINUTES_PER_DAY))
                else -> mergeWindows(rule.ranges)
            }
            for (weekday in rule.days) {
                days[weekday] = windows
            }
        }
        return days.toList()
    }

    private fun minutesUntilClose(schedule: List<List<TimeRange>>, day: Int, minute: Int): Int? {
        for (window in schedule[day]) {
            val sameDayEnd = minOf(window.endExclusive, MINUTES_PER_DAY)
            if (minute >= window.startMinute && minute < sameDayEnd) {
                var closeAt = window.endExclusive
                if (closeAt == MINUTES_PER_DAY) {
                    val continuation = schedule[(day + 1) % 7].firstOrNull { it.startMinute == 0 }
                    if (continuation != null) {
                        closeAt = MINUTES_PER_DAY + continuation.endExclusive.coerceAtMost(MINUTES_PER_DAY)
                    }
                }
                return closeAt - minute
            }
        }
        val yesterday = schedule[(day + 6) % 7]
        for (window in yesterday) {
            if (window.endExclusive <= MINUTES_PER_DAY) continue
            val spillEnd = window.endExclusive - MINUTES_PER_DAY
            if (minute < spillEnd) return spillEnd - minute
        }
        return null
    }

    private fun mergeWindows(ranges: List<TimeRange>): List<TimeRange> {
        if (ranges.isEmpty()) return emptyList()
        val sorted = ranges.sortedBy { it.startMinute }
        val merged = ArrayList<TimeRange>(sorted.size)
        var current = sorted.first()
        for (next in sorted.drop(1)) {
            if (next.startMinute <= current.endExclusive) {
                current = TimeRange(current.startMinute, maxOf(current.endExclusive, next.endExclusive))
            } else {
                merged += current
                current = next
            }
        }
        merged += current
        return merged
    }

    private data class TimeRange(
        val startMinute: Int,
        val endExclusive: Int,
    )

    private data class Rule(
        val days: Set<Int>,
        val ranges: List<TimeRange>,
        val off: Boolean,
        val always: Boolean,
    )

    private fun compile(raw: String): List<Rule>? {
        synchronized(cache) {
            cache[raw]?.let { return it.rules }
        }
        val parsed = parse(raw)
        synchronized(cache) {
            cache[raw] = Compiled(parsed)
        }
        return parsed
    }

    private fun parse(raw: String): List<Rule>? {
        val stripped = COMMENT_REGEX.replace(raw, " ").trim()
        if (stripped.isEmpty()) return null
        val parts = stripped.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val rules = ArrayList<Rule>(parts.size)
        for (part in parts) {
            when (val parsed = parseRuleResult(part)) {
                null -> return null
                ParsedRule.Skip -> Unit
                is ParsedRule.Ready -> rules += parsed.rule
            }
        }
        return rules.takeIf { it.isNotEmpty() }
    }

    private fun parseRuleResult(part: String): ParsedRule? {
        val compact = WHITESPACE_REGEX.replace(part, "")
        if (compact.equals("24/7", ignoreCase = true) || part.equals("open", ignoreCase = true)) {
            return ParsedRule.Ready(Rule(days = ALL_DAYS, ranges = emptyList(), off = false, always = true))
        }
        val timeMatches = TIME_REGEX.findAll(part).toList()
        val ranges = ArrayList<TimeRange>(timeMatches.size)
        for (match in timeMatches) {
            ranges += parseRange(match) ?: return null
        }
        val atoms = DAY_ATOM_REGEX.findAll(part).toList()
        var sawRealDay = false
        var sawHoliday = false
        val days = LinkedHashSet<Int>()
        for (atom in atoms) {
            val startToken = atom.groupValues[1]
            val endToken = atom.groupValues[2]
            val startHoliday = isHoliday(startToken)
            val endHoliday = endToken.isNotEmpty() && isHoliday(endToken)
            if (startHoliday || endHoliday) {
                if (endToken.isNotEmpty() && startHoliday != endHoliday) return null
                sawHoliday = true
                continue
            }
            val startDay = dayIndex(startToken) ?: return null
            sawRealDay = true
            if (endToken.isEmpty()) {
                days += startDay
            } else {
                val endDay = dayIndex(endToken) ?: return null
                days += expandDays(startDay, endDay)
            }
        }
        if (!sawRealDay && sawHoliday) return ParsedRule.Skip

        var rest = TIME_REGEX.replace(part, " ")
        rest = DAY_ATOM_REGEX.replace(rest, " ")
        val off = OFF_REGEX.containsMatchIn(rest)
        val openWord = OPEN_REGEX.containsMatchIn(rest)
        rest = KEYWORD_REGEX.replace(rest, " ")
        rest = rest.replace(",", " ").trim()
        if (rest.isNotEmpty()) return null

        val effectiveDays = if (days.isEmpty()) ALL_DAYS else days
        if (off) {
            if (ranges.isNotEmpty()) return null
            return ParsedRule.Ready(Rule(days = effectiveDays, ranges = emptyList(), off = true, always = false))
        }
        if (ranges.isEmpty()) {
            if (!openWord) return null
            return ParsedRule.Ready(
                Rule(
                    days = effectiveDays,
                    ranges = listOf(TimeRange(0, MINUTES_PER_DAY)),
                    off = false,
                    always = false,
                ),
            )
        }
        return ParsedRule.Ready(Rule(days = effectiveDays, ranges = ranges, off = false, always = false))
    }

    private sealed interface ParsedRule {
        data class Ready(val rule: Rule) : ParsedRule
        data object Skip : ParsedRule
    }

    private fun parseRange(match: MatchResult): TimeRange? {
        val start = clockMinute(match.groupValues[1].toInt(), match.groupValues[2].toInt()) ?: return null
        var end = clockMinute(match.groupValues[3].toInt(), match.groupValues[4].toInt()) ?: return null
        if (start >= MINUTES_PER_DAY || start == end) return null
        if (end == 0) end = MINUTES_PER_DAY
        if (end <= start) end += MINUTES_PER_DAY
        if (end > MINUTES_PER_DAY * 2) return null
        return TimeRange(start, end)
    }

    private fun clockMinute(hour: Int, minute: Int): Int? {
        if (minute !in 0..59) return null
        if (hour == 24 && minute == 0) return MINUTES_PER_DAY
        if (hour !in 0..23) return null
        return hour * 60 + minute
    }

    private fun dayIndex(token: String): Int? = DAY_INDEX[token.lowercase()]

    private fun isHoliday(token: String): Boolean {
        val lower = token.lowercase()
        return lower == "ph" || lower == "sh"
    }

    private fun expandDays(start: Int, end: Int): Set<Int> {
        val days = LinkedHashSet<Int>()
        var day = start
        while (days.size < 7) {
            days += day
            if (day == end) break
            day = (day + 1) % 7
        }
        return days
    }

    private data class Compiled(val rules: List<Rule>?)

    companion object {
        private const val MINUTES_PER_DAY = 24 * 60
        private const val CLOSING_SOON_MINUTES = 45

        private val ALL_DAYS: Set<Int> = (0..6).toSet()
        private val DAY_INDEX = mapOf(
            "mo" to 0,
            "tu" to 1,
            "we" to 2,
            "th" to 3,
            "fr" to 4,
            "sa" to 5,
            "su" to 6,
        )
        private val COMMENT_REGEX = Regex("\"[^\"]*\"")
        private val WHITESPACE_REGEX = Regex("""\s+""")
        private val TIME_REGEX = Regex("""(?<!\d)(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})(?!\d)""")
        private val DAY_ATOM_REGEX = Regex(
            """(?i)\b(Mo|Tu|We|Th|Fr|Sa|Su|PH|SH)(?:\s*-\s*(Mo|Tu|We|Th|Fr|Sa|Su|PH|SH))?\b""",
        )
        private val KEYWORD_REGEX = Regex("""(?i)\b(off|closed|open)\b""")
        private val OFF_REGEX = Regex("""(?i)\b(off|closed)\b""")
        private val OPEN_REGEX = Regex("""(?i)\bopen\b""")
        private const val CACHE_LIMIT = 512
        private val cache = object : LinkedHashMap<String, Compiled>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Compiled>?): Boolean {
                return size > CACHE_LIMIT
            }
        }
    }
}
