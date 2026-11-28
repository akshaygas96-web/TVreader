package com.example.tvreader

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_PENDING_ALERTS = 10
private const val MAX_LOG_ENTRIES = 15
private const val DEDUPE_WINDOW_MS = 5_000L
private const val DEDUPE_TTL_MS = 30_000L

class TvReaderService : NotificationListenerService(), TextToSpeech.OnInitListener {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var counter = 0L
    private val pending = ArrayDeque<String>()
    private val activeUtterances = mutableSetOf<String>()
    private val recentFingerprints = LinkedHashMap<String, Long>()
    private var focusRequest: AudioFocusRequest? = null

    private val speechAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }

    private val stopReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_STOP_SPEAKING) {
                pending.clear()
                activeUtterances.clear()
                tts?.stop()
                abandonAudioFocus()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stopReceiver, IntentFilter(ACTION_STOP_SPEAKING), Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(stopReceiver, IntentFilter(ACTION_STOP_SPEAKING))
        }
        initTts()
    }

    private fun initTts() {
        ready = false
        tts?.shutdown()
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        mainHandler.post {
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@post
                engine.language = Locale.getDefault()
                engine.setAudioAttributes(speechAttributes)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { handleUtteranceFinished(utteranceId) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { handleUtteranceFinished(utteranceId) }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post { handleUtteranceFinished(utteranceId) }
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        mainHandler.post { handleUtteranceFinished(utteranceId) }
                    }
                })
                ready = true
                while (pending.isNotEmpty()) {
                    speakQueued(pending.removeFirst())
                }
            } else {
                ready = false
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != TV_PACKAGE) return

        val notification = sbn.notification
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, true)) return

        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val trimmedTitle = title.trim()
        val trimmedBody = body.trim()
        val raw = listOf(trimmedTitle, trimmedBody)
            .filter { it.isNotEmpty() }
            .joinToString(". ")
        if (raw.isBlank()) return

        if (isDuplicate(sbn.key, raw)) return

        val speechInput = if (
            trimmedBody.isNotEmpty() &&
            trimmedTitle.startsWith("Alert on ", ignoreCase = true)
        ) {
            trimmedBody
        } else {
            raw
        }

        val includeTime = prefs.getBoolean(KEY_INCLUDE_TIME, true)
        val spokenText = cleanForSpeech(speechInput, includeTime = includeTime)
        if (spokenText.isBlank()) return

        if (prefs.getBoolean(KEY_SKIP_CALLS, true) && isInCall()) {
            appendLog(prefs, raw, "[Skipped during call] $spokenText")
            return
        }

        appendLog(prefs, raw, spokenText)

        if (ready) {
            speakQueued(spokenText)
        } else {
            enqueuePending(spokenText)
        }
    }

    private fun isDuplicate(key: String, raw: String): Boolean {
        val now = System.currentTimeMillis()
        val iterator = recentFingerprints.entries.iterator()
        while (iterator.hasNext()) {
            if (now - iterator.next().value > DEDUPE_TTL_MS) {
                iterator.remove()
            }
        }
        val fingerprint = "$key|$raw"
        val previous = recentFingerprints[fingerprint]
        if (previous != null && now - previous < DEDUPE_WINDOW_MS) {
            return true
        }
        recentFingerprints[fingerprint] = now
        return false
    }

    private fun isInCall(): Boolean {
        val am = getSystemService(AUDIO_SERVICE) as? AudioManager ?: return false
        return am.mode == AudioManager.MODE_IN_CALL ||
            am.mode == AudioManager.MODE_IN_COMMUNICATION ||
            am.mode == AudioManager.MODE_RINGTONE
    }

    private fun enqueuePending(text: String) {
        while (pending.size >= MAX_PENDING_ALERTS) {
            pending.removeFirst()
        }
        pending.addLast(text)
    }

    private fun applyTtsPreferences(prefs: SharedPreferences) {
        val engine = tts ?: return
        val rate = prefs.getFloat(KEY_SPEECH_RATE, 1.0f).coerceIn(0.5f, 2.0f)
        engine.setSpeechRate(rate)

        val savedVoiceName = prefs.getString(KEY_VOICE_NAME, null)
        if (savedVoiceName.isNullOrEmpty()) {
            val def = engine.defaultVoice
            if (def != null && engine.voice?.name != def.name) {
                engine.voice = def
            }
        } else {
            val matchingVoice = engine.voices?.firstOrNull { it.name == savedVoiceName }
            if (matchingVoice != null && engine.voice?.name != matchingVoice.name) {
                engine.voice = matchingVoice
            }
        }
    }

    private fun speakQueued(text: String) {
        val engine = tts
        if (engine == null) {
            enqueuePending(text)
            initTts()
            return
        }

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        applyTtsPreferences(prefs)

        counter++
        val utteranceId = "tv$counter"
        requestAudioFocus()
        activeUtterances.add(utteranceId)

        val result = engine.speak(text, TextToSpeech.QUEUE_ADD, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            activeUtterances.remove(utteranceId)
            if (activeUtterances.isEmpty()) abandonAudioFocus()
            enqueuePending(text)
            initTts()
        }
    }

    private fun handleUtteranceFinished(utteranceId: String?) {
        if (utteranceId != null) {
            activeUtterances.remove(utteranceId)
        }
        if (activeUtterances.isEmpty()) {
            abandonAudioFocus()
        }
    }

    private fun requestAudioFocus() {
        if (focusRequest != null) return
        val am = getSystemService(AUDIO_SERVICE) as? AudioManager ?: return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(speechAttributes)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener { }
            .build()
        if (am.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            focusRequest = request
        }
    }

    private fun abandonAudioFocus() {
        val request = focusRequest ?: return
        val am = getSystemService(AUDIO_SERVICE) as? AudioManager ?: return
        am.abandonAudioFocusRequest(request)
        focusRequest = null
    }

    private fun appendLog(prefs: SharedPreferences, raw: String, spoken: String) {
        val timestamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val existing = try {
            JSONArray(prefs.getString(KEY_RECENT_LOGS, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }

        val updated = JSONArray()
        updated.put(
            JSONObject().apply {
                put("time", timestamp)
                put("raw", raw)
                put("spoken", spoken)
            }
        )
        for (i in 0 until minOf(existing.length(), MAX_LOG_ENTRIES - 1)) {
            updated.put(existing.getJSONObject(i))
        }
        prefs.edit().putString(KEY_RECENT_LOGS, updated.toString()).apply()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        try {
            unregisterReceiver(stopReceiver)
        } catch (_: IllegalArgumentException) {
        }
        abandonAudioFocus()
        tts?.shutdown()
        super.onDestroy()
    }
}
