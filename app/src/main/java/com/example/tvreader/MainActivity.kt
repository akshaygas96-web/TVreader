package com.example.tvreader

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import org.json.JSONArray
import java.util.Locale

class MainActivity : Activity() {
    private var tts: TextToSpeech? = null
    private lateinit var status: TextView
    private lateinit var logsView: TextView
    private lateinit var prefs: SharedPreferences
    private var availableVoices: List<Voice> = emptyList()

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == KEY_RECENT_LOGS) {
            runOnUiThread { renderLogs() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val pad = (16 * resources.displayMetrics.density).toInt()

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        status = TextView(this).apply {
            textSize = 16f
            setPadding(0, 0, 0, pad / 2)
        }
        col.addView(status)

        col.addView(Button(this).apply {
            text = "1. Grant notification access"
            setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        })

        col.addView(TextView(this).apply {
            text = "Android 13+: if toggle is greyed out, tap App Info → ⋮ → Allow restricted settings."
            textSize = 12f
            alpha = 0.75f
            setPadding(0, 4, 0, pad / 2)
            setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", packageName, null)
                    }
                )
            }
        })

        col.addView(Button(this).apply {
            text = "2. Battery settings (set to Unrestricted)"
            setOnClickListener { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        })

        col.addView(Switch(this).apply {
            text = "Read TradingView alerts aloud"
            isChecked = prefs.getBoolean(KEY_ENABLED, true)
            setPadding(0, pad / 2, 0, pad / 4)
            setOnCheckedChangeListener { _, on ->
                prefs.edit().putBoolean(KEY_ENABLED, on).apply()
            }
        })

        col.addView(Switch(this).apply {
            text = "Speak alert timestamp"
            isChecked = prefs.getBoolean(KEY_INCLUDE_TIME, true)
            setPadding(0, pad / 4, 0, pad / 4)
            setOnCheckedChangeListener { _, on ->
                prefs.edit().putBoolean(KEY_INCLUDE_TIME, on).apply()
            }
        })

        col.addView(Switch(this).apply {
            text = "Mute during phone calls"
            isChecked = prefs.getBoolean(KEY_SKIP_CALLS, true)
            setPadding(0, pad / 4, 0, pad / 2)
            setOnCheckedChangeListener { _, on ->
                prefs.edit().putBoolean(KEY_SKIP_CALLS, on).apply()
            }
        })

        val savedRate = prefs.getFloat(KEY_SPEECH_RATE, 1.0f).coerceIn(0.5f, 2.0f)
        val speedLabel = TextView(this).apply {
            text = "Speech speed: ${String.format(Locale.US, "%.2fx", savedRate)}"
            setPadding(0, pad / 4, 0, 4)
        }
        col.addView(speedLabel)

        val speedSlider = SeekBar(this).apply {
            max = 15 // Steps 0..15 -> 0.50x..2.00x (0.10x per step)
            progress = ((savedRate - 0.5f) * 10).toInt().coerceIn(0, 15)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    val rate = 0.5f + (value * 0.1f)
                    speedLabel.text = "Speech speed: ${String.format(Locale.US, "%.2fx", rate)}"
                    if (fromUser) {
                        prefs.edit().putFloat(KEY_SPEECH_RATE, rate).apply()
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        col.addView(speedSlider)

        col.addView(TextView(this).apply {
            text = "Voice:"
            setPadding(0, pad / 2, 0, 4)
        })
        val voiceSpinner = Spinner(this)
        col.addView(voiceSpinner)

        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, pad / 2, 0, pad / 2)
        }
        buttonRow.addView(Button(this).apply {
            text = "Test voice"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val engine = tts ?: return@setOnClickListener
                engine.setSpeechRate(prefs.getFloat(KEY_SPEECH_RATE, 1.0f).coerceIn(0.5f, 2.0f))

                val savedVoiceName = prefs.getString(KEY_VOICE_NAME, null)
                if (savedVoiceName.isNullOrEmpty()) {
                    engine.defaultVoice?.let { engine.voice = it }
                } else {
                    availableVoices.firstOrNull { it.name == savedVoiceName }?.let {
                        engine.voice = it
                    }
                }

                val sample = "BTCUSDT.P · 5m chart : 14:30:00 IST Buyer's 1h AVWAP High ▲ @ 64350.50"
                val includeTime = prefs.getBoolean(KEY_INCLUDE_TIME, true)
                engine.speak(
                    cleanForSpeech(sample, includeTime = includeTime),
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "test"
                )
            }
        })
        buttonRow.addView(Button(this).apply {
            text = "Stop"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                tts?.stop()
                sendBroadcast(Intent(ACTION_STOP_SPEAKING).setPackage(packageName))
            }
        })
        col.addView(buttonRow)

        val logHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, pad / 2, 0, 4)
        }
        logHeaderRow.addView(TextView(this).apply {
            text = "Recent alerts"
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        logHeaderRow.addView(Button(this).apply {
            text = "Clear"
            setOnClickListener {
                prefs.edit().remove(KEY_RECENT_LOGS).apply()
                renderLogs()
            }
        })
        col.addView(logHeaderRow)

        logsView = TextView(this).apply {
            textSize = 13f
            setPadding(0, 4, 0, pad)
        }
        col.addView(logsView)

        val scroll = ScrollView(this).apply {
            fitsSystemWindows = true
            addView(col)
        }
        setContentView(scroll)

        tts = TextToSpeech(this) { statusCode ->
            if (statusCode == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                engine.language = Locale.getDefault()

                val voices = engine.voices
                    ?.filter { !it.isNetworkConnectionRequired }
                    ?.sortedWith(compareBy({ it.locale.displayName }, { it.name }))
                    .orEmpty()

                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    availableVoices = voices

                    val labels = listOf("System default") + voices.mapIndexed { index, v ->
                        "${index + 1}. ${v.locale.displayName} (${v.name})"
                    }

                    val adapter = ArrayAdapter(
                        this,
                        android.R.layout.simple_spinner_dropdown_item,
                        labels
                    )
                    voiceSpinner.adapter = adapter

                    val savedVoiceName = prefs.getString(KEY_VOICE_NAME, null)
                    val savedIndex = if (savedVoiceName.isNullOrEmpty()) {
                        0
                    } else {
                        val idx = voices.indexOfFirst { it.name == savedVoiceName }
                        if (idx >= 0) idx + 1 else 0
                    }
                    voiceSpinner.setSelection(savedIndex, false)

                    voiceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                            if (pos == 0) {
                                prefs.edit().remove(KEY_VOICE_NAME).apply()
                            } else {
                                val selected = availableVoices.getOrNull(pos - 1) ?: return
                                prefs.edit().putString(KEY_VOICE_NAME, selected.name).apply()
                            }
                        }
                        override fun onNothingSelected(parent: AdapterView<*>?) {}
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        val serviceComponent = ComponentName(this, TvReaderService::class.java)
        val enabledListeners = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
        val enabled = enabledListeners.split(':').any {
            it == serviceComponent.flattenToString() || it == serviceComponent.flattenToShortString()
        }
        status.text = if (enabled) "Notification access: ON" else "Notification access: OFF (tap button 1)"
        if (enabled) {
            try {
                NotificationListenerService.requestRebind(serviceComponent)
            } catch (_: Exception) {
            }
        }
        renderLogs()
    }

    override fun onPause() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        super.onPause()
    }

    private fun renderLogs() {
        val rawJson = prefs.getString(KEY_RECENT_LOGS, "[]") ?: "[]"
        val array = try {
            JSONArray(rawJson)
        } catch (_: Exception) {
            JSONArray()
        }
        if (array.length() == 0) {
            logsView.text = "No TradingView alerts captured yet."
            return
        }
        val sb = StringBuilder()
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val time = item.optString("time")
            val spoken = item.optString("spoken")
            val raw = item.optString("raw")
            sb.append("[$time] ").append(spoken).append('\n')
            sb.append("Raw: ").append(raw)
            if (i < array.length() - 1) sb.append("\n\n")
        }
        logsView.text = sb.toString()
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}
