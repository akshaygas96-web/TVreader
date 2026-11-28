package com.example.tvreader

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity() {
    private var tts: TextToSpeech? = null
    private lateinit var status: TextView
    private lateinit var prefs: SharedPreferences
    private var availableVoices: List<Voice> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        status = TextView(this).apply { textSize = 16f }
        col.addView(status)

        col.addView(Button(this).apply {
            text = "1. Grant notification access"
            setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        })

        col.addView(Button(this).apply {
            text = "2. Battery settings (set to Unrestricted)"
            setOnClickListener { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        })

        col.addView(Switch(this).apply {
            text = "Read TradingView alerts aloud"
            isChecked = prefs.getBoolean(KEY_ENABLED, true)
            setOnCheckedChangeListener { _, on ->
                prefs.edit().putBoolean(KEY_ENABLED, on).apply()
            }
        })

        // --- NEW: Speech Speed Control (0.5x to 2.0x) ---
        val savedRate = prefs.getFloat(KEY_SPEECH_RATE, 1.0f)
        val speedLabel = TextView(this).apply {
            text = "Speech speed: ${String.format(Locale.US, "%.2fx", savedRate)}"
            setPadding(0, pad / 2, 0, 4)
        }
        col.addView(speedLabel)

        val speedSlider = SeekBar(this).apply {
            max = 15 // Steps from 0 to 15 -> maps to 0.50x through 2.00x (0.10x per step)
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

        // --- NEW: Voice Picker Dropdown ---
        col.addView(TextView(this).apply {
            text = "Voice:"
            setPadding(0, pad / 2, 0, 4)
        })
        val voiceSpinner = Spinner(this)
        col.addView(voiceSpinner)

        // --- Test Voice Button (applies saved speed & voice before speaking) ---
        col.addView(Button(this).apply {
            text = "Test voice"
            setOnClickListener {
                val engine = tts ?: return@setOnClickListener
                engine.setSpeechRate(prefs.getFloat(KEY_SPEECH_RATE, 1.0f))

                val savedVoiceName = prefs.getString(KEY_VOICE_NAME, null)
                val chosenVoice = availableVoices.firstOrNull { it.name == savedVoiceName }
                if (chosenVoice != null) {
                    engine.voice = chosenVoice
                }

                engine.speak(
                    cleanForSpeech("5 minute chart. Buyer's 1 hour AVWAP High crossed ▲ @ 24350"),
                    TextToSpeech.QUEUE_FLUSH, null, "test"
                )
            }
        })

        setContentView(col)

        // Initialize TTS and populate the Voice Spinner
        tts = TextToSpeech(this) { statusCode ->
            if (statusCode == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                engine.language = Locale.getDefault()

                // Filter to fast offline voices and sort by language
                availableVoices = engine.voices
                    ?.filter { !it.isNetworkConnectionRequired }
                    ?.sortedWith(compareBy({ it.locale.displayName }, { it.name }))
                    .orEmpty()

                val labels = availableVoices.mapIndexed { index, v ->
                    "${index + 1}. ${v.locale.displayName} (${v.name})"
                }

                val adapter = ArrayAdapter(
                    this,
                    android.R.layout.simple_spinner_dropdown_item,
                    labels
                )
                voiceSpinner.adapter = adapter

                // Restore previously saved voice selection in the dropdown
                val savedVoiceName = prefs.getString(KEY_VOICE_NAME, null)
                val savedIndex = availableVoices.indexOfFirst { it.name == savedVoiceName }
                if (savedIndex >= 0) {
                    voiceSpinner.setSelection(savedIndex)
                }

                voiceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                        val selected = availableVoices.getOrNull(pos) ?: return
                        prefs.edit().putString(KEY_VOICE_NAME, selected.name).apply()
                    }
                    override fun onNothingSelected(parent: AdapterView<*>?) {}
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true
        status.text = if (enabled) "Notification access: ON" else "Notification access: OFF (tap button 1)"
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}
