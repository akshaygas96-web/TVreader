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

private val ALERT_TITLE_PREFIX = Regex(
    """^Alert\s+on\s+[A-Z0-9_!/.-]+(?:\.P)?\s*[.:-]?\s*(?=\S)""",
    RegexOption.IGNORE_CASE
)
private val UNIT_REGEX = Regex("""(\d+)\s*([mhdw])\b""", RegexOption.IGNORE_CASE)
private val STANDALONE_DAY_REGEX = Regex("""\bD\b""")
private val STANDALONE_WEEK_REGEX = Regex("""\bW\b""")

// Captures: 1=Symbol, 2=Timeframe, 3=HH:MM, 4=Indicator, 5=Direction, 6=Price
private val ALERT_PATTERN = Regex(
    """^([A-Z0-9_!/.-]+?)(?:\.P)?\s*[.·•]\s*(\d+\s*[mhdw]|[dw])\s*chart\.?\s*:?\s*(\d{1,2}:\d{2})(?::\d{2})?\s*(?:IST|UTC|EST|EDT|GMT)?\s*(.+?)\s*(▲|▼)\s*@\s*([\d.,]+)""",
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
private val BUYER_SELLER_REGEX = Regex("""\b(Buyer(?:'?s)?|Seller(?:'?s)?)\b""", RegexOption.IGNORE_CASE)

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
        .replace(STANDALONE_DAY_REGEX, "Day")
        .replace(STANDALONE_WEEK_REGEX, "Week")

private fun String.expandTimeframe(): String =
    when (trim().lowercase()) {
        "d" -> "Day"
        "w" -> "Week"
        else -> expandTimeUnits()
    }

private fun String.pronounceAcronyms(): String =
    replace(AVWAP_REGEX, "AV wap")
        .replace(VWAP_REGEX, "Vwap")

// Inserts a brief TTS pause before "Buyer's" / "Seller's" (change ", " to "... " for a longer pause)
private fun String.pauseBeforePartyWords(): String =
    replace(BUYER_SELLER_REGEX) { ", ${it.value}" }

private fun String.cleanSymbol(): String =
    replace("/", " ")
        .replace("_", " ")
        .replace(Regex("\\s+"), " ")
        .trim()

private fun String.normalizePunctuation(): String =
    replace(Regex("\\s+"), " ")
        .replace(Regex("""\s+,\s*"""), ", ")
        .replace(Regex(""",(?!\d|\s|$)"""), ", ")
        .replace(Regex("""(?:,\s*){2,}"""), ", ")
        .trim()
        .trimStart(',', ' ')
        
fun cleanForSpeech(raw: String, includeTime: Boolean = true): String {
    val normalized = raw.replace("\n", " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .replace(ALERT_TITLE_PREFIX, "")
        .trim()
    if (normalized.isBlank() || normalized == ".") return ""

    val match = ALERT_PATTERN.find(normalized)
    if (match != null) {
        val symbol = match.groupValues[1].cleanSymbol()
        val timeframe = match.groupValues[2].expandTimeframe()
        val time = match.groupValues[3]
        val indicator = match.groupValues[4]
            .replace(Regex("""\(([^)]+)\)""")) { " of ${it.groupValues[1]} " }
            .expandTimeUnits()
            .pronounceAcronyms()
            .pauseBeforePartyWords()
        val direction = when (match.groupValues[5]) {
            "▲" -> "crossed above"
            "▼" -> "crossed below"
            else -> ""
        }
        val price = match.groupValues[6]

        val timeSegment = if (includeTime) "at $time, " else ""
        return "On $timeframe chart, $timeSegment$symbol $direction $indicator at $price"
            .normalizePunctuation()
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
        .replace("▲", " crossed above ")
        .replace("▼", " crossed below ")
        .replace("@", " at ")
        .replace("•", " ")
        .replace("·", " ")
        .replace("/", " ")
        .expandTimeUnits()
        .pronounceAcronyms()
        .pauseBeforePartyWords()
        .normalizePunctuation()
}
