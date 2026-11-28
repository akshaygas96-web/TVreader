package com.example.tvreader

import android.app.Notification
import android.media.AudioAttributes
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import java.util.Locale

const val TV_PACKAGE = "com.tradingview.tradingviewapp"
const val PREFS = "tv"

private val UNIT_REGEX = Regex("""(\d+)\s*([mhdw])\b""", RegexOption.IGNORE_CASE)

// Captures: 1=Symbol, 2=Timeframe, 3=HH:MM, 4=Indicator, 5=Direction, 6=Price
private val ALERT_PATTERN = Regex(
    """^([A-Z0-9]+)(?:\.P)?\s*[.·•]\s*(\d+[mhdw])\s*chart\s*:(\d{1,2}:\d{2})(?::\d{2})?\s*(?:IST)?\s*(.+?)\s*(▲|▼)\s*@\s*([\d.,]+)""",
    RegexOption.IGNORE_CASE
)

private val UNITS = mapOf(
    "m" to "minutes",
    "h" to "hour",
    "d" to "day",
    "w" to "week"
)

fun String.expandTimeUnits(): String =
    replace(UNIT_REGEX) { match ->
        val number = match.groupValues[1]
        val unitKey = match.groupValues[2].lowercase()
        val fullUnit = UNITS[unitKey] ?: unitKey
        "$number $fullUnit"
    }

fun cleanForSpeech(raw: String): String {
    val normalized = raw.replace("\n", " ").replace(Regex("\\s+"), " ").trim()
    val match = ALERT_PATTERN.find(normalized)

    if (match != null) {
        val symbol = match.groupValues[1]
        val timeframe = match.groupValues[2].expandTimeUnits()
        val time = match.groupValues[3]
        val indicator = match.groupValues[4]
            .replace(Regex("""\(([^)]+)\)""")) { " of ${it.groupValues[1]} " }
            .expandTimeUnits()
        val direction = when (match.groupValues[5]) {
            "▲" -> "crossed up"
            "▼" -> "crossed down"
            else -> ""
        }
        val price = match.groupValues[6]

        return "On $timeframe chart, at $time o'clock, $symbol $direction $indicator at $price"
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    // Fallback for any other TradingView notification format
    return normalized
        .replace(".P", "")
        .replace("▲", " crossed up ")
        .replace("▼", " crossed down ")
        .replace("@", " at ")
        .replace("•", " ")
        .replace("·", " ")
        .expandTimeUnits()
        .replace(Regex("\\s+"), " ")
        .trim()
}

class TvReaderService : NotificationListenerService(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var counter = 0L
    private val pending = ArrayDeque<String>()

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.getDefault()
            tts?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            ready = true
            while (pending.isNotEmpty()) speakQueued(pending.removeFirst())
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val p = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (!p.getBoolean("on", true)) return
        if (sbn.packageName != TV_PACKAGE) return
        val e = sbn.notification.extras
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (e.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val text = cleanForSpeech("$title. $body")
        if (text.isBlank() || text == ".") return
        if (ready) speakQueued(text) else pending.addLast(text)
    }

    private fun speakQueued(text: String) {
        counter++
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "tv$counter")
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}
