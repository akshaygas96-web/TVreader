package com.example.tvreader

const val TV_PACKAGE = "com.tradingview.tradingviewapp"
const val PREFS = "tv"
const val KEY_ENABLED = "on"
const val KEY_SPEECH_RATE = "speech_rate"
const val KEY_VOICE_NAME = "voice_name"
const val KEY_SKIP_CALLS = "skip_calls"
const val KEY_INCLUDE_TIME = "include_time"
const val KEY_RECENT_LOGS = "recent_logs"
const val ACTION_STOP_SPEAKING = "com.example.tvreader.ACTION_STOP_SPEAKING"

private val UNIT_REGEX = Regex("""(\d+)\s*([mhdw])\b""", RegexOption.IGNORE_CASE)

// Captures: 1=Symbol, 2=Timeframe, 3=HH:MM, 4=Indicator, 5=Direction, 6=Price
private val ALERT_PATTERN = Regex(
    """^([A-Z0-9_!/.-]+?)(?:\.P)?\s*[.·•]\s*(\d+\s*[mhdw])\s*chart\.?\s*:?\s*(\d{1,2}:\d{2})(?::\d{2})?\s*(?:IST|UTC|EST|EDT|GMT)?\s*(.+?)\s*(▲|▼)\s*@\s*([\d.,]+)""",
    RegexOption.IGNORE_CASE
)

// Matches timestamps in fallback text like "14:30:00 IST" or ":14:30 IST"
private val FALLBACK_TIME_REGEX = Regex(
    """:?\b(\d{1,2}:\d{2})(?::\d{2})?\s*(?:IST|UTC|EST|EDT|GMT)?\b""",
    RegexOption.IGNORE_CASE
)

private val PERP_SUFFIX_REGEX = Regex("""\.P\b""", RegexOption.IGNORE_CASE)
private val TIMEZONE_REGEX = Regex("""\b(?:IST|UTC|EST|EDT|GMT)\b""", RegexOption.IGNORE_CASE)
private val AVWAP_REGEX = Regex("""\bAVWAP\b""", RegexOption.IGNORE_CASE)
private val VWAP_REGEX = Regex("""\bVWAP\b""", RegexOption.IGNORE_CASE)

fun String.expandTimeUnits(): String =
    replace(UNIT_REGEX) { match ->
        val number = match.groupValues[1]
        val isSingular = number.toLongOrNull() == 1L
        val fullUnit = when (match.groupValues[2].lowercase()) {
            "m" -> if (isSingular) "minute" else "minutes"
            "h" -> if (isSingular) "hour" else "hours"
            "d" -> if (isSingular) "day" else "days"
            "w" -> if (isSingular) "week" else "weeks"
            else -> match.groupValues[2]
        }
        "$number $fullUnit"
    }

private fun String.pronounceAcronyms(): String =
    replace(AVWAP_REGEX, "Avwap")
        .replace(VWAP_REGEX, "Vwap")

private fun String.cleanSymbol(): String =
    replace("/", " ")
        .replace("_", " ")
        .replace(Regex("\\s+"), " ")
        .trim()

fun cleanForSpeech(raw: String, includeTime: Boolean = true): String {
    val normalized = raw.replace("\n", " ").replace(Regex("\\s+"), " ").trim()
    if (normalized.isBlank() || normalized == ".") return ""

    val match = ALERT_PATTERN.find(normalized)
    if (match != null) {
        val symbol = match.groupValues[1].cleanSymbol()
        val timeframe = match.groupValues[2].expandTimeUnits()
        val time = match.groupValues[3]
        val indicator = match.groupValues[4]
            .replace(Regex("""\(([^)]+)\)""")) { " of ${it.groupValues[1]} " }
            .expandTimeUnits()
            .pronounceAcronyms()
        val direction = when (match.groupValues[5]) {
            "▲" -> "crossed up"
            "▼" -> "crossed down"
            else -> ""
        }
        val price = match.groupValues[6]

        val timeSegment = if (includeTime) "at $time, " else ""
        return "On $timeframe chart, $timeSegment$symbol $direction $indicator at $price"
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    // Fallback for any other TradingView notification format
    return normalized
        .replace(PERP_SUFFIX_REGEX, "")
        .let { text ->
            if (includeTime) {
                text.replace(FALLBACK_TIME_REGEX) { " at ${it.groupValues[1]} " }
            } else {
                text.replace(FALLBACK_TIME_REGEX, " ")
            }
        }
        .replace(TIMEZONE_REGEX, "")
        .replace("▲", " crossed up ")
        .replace("▼", " crossed down ")
        .replace("@", " at ")
        .replace("•", " ")
        .replace("·", " ")
        .replace("/", " ")
        .expandTimeUnits()
        .pronounceAcronyms()
        .replace(Regex("\\s+"), " ")
        .trim()
}
