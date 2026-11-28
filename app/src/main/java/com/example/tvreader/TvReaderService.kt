package com.example.tvreader

import android.app.Notification
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import java.util.Locale

const val TV_PACKAGE = "com.tradingview.tradingviewapp"
const val PREFS = "tv"
const val KEY_ENABLED = "on"
const val KEY_SPEECH_RATE = "speech_rate" // Float, default 1.0f
const val KEY_VOICE_NAME = "voice_name"   // String, voice.name

// ... [Keep UNIT_REGEX, ALERT_PATTERN, UNITS, expandTimeUnits(), and cleanForSpeech() unchanged] ...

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
        if (!p.getBoolean(KEY_ENABLED, true)) return
        if (sbn.packageName != TV_PACKAGE) return

        val e = sbn.notification.extras
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (e.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val text = cleanForSpeech("$title. $body")

        if (text.isBlank() || text == ".") return
        if (ready) speakQueued(text) else pending.addLast(text)
    }

    private fun applyTtsPreferences(prefs: SharedPreferences) {
        val engine = tts ?: return

        // 1. Apply custom speech rate (1.0f is normal; 0.5f is half speed; 2.0f is double)
        val rate = prefs.getFloat(KEY_SPEECH_RATE, 1.0f)
        engine.setSpeechRate(rate)

        // 2. Apply custom voice if saved and available on the device
        val savedVoiceName = prefs.getString(KEY_VOICE_NAME, null)
        if (!savedVoiceName.isNullOrEmpty()) {
            val matchingVoice = engine.voices?.firstOrNull { it.name == savedVoiceName }
            if (matchingVoice != null && engine.voice?.name != matchingVoice.name) {
                engine.voice = matchingVoice
            }
        }
    }

    private fun speakQueued(text: String) {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        applyTtsPreferences(prefs)

        counter++
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "tv$counter")
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}
