package com.example.tvreader

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity() {
    private var tts: TextToSpeech? = null
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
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
            isChecked = prefs.getBoolean("on", true)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("on", on).apply() }
        })
        col.addView(Button(this).apply {
            text = "Test voice"
            setOnClickListener {
                tts?.speak(
                    cleanForSpeech("5 minute chart. Buyer's 1 hour AVWAP High crossed ▲ @ 24350"),
                    TextToSpeech.QUEUE_FLUSH, null, "test"
                )
            }
        })
        setContentView(col)
        tts = TextToSpeech(this) { if (it == TextToSpeech.SUCCESS) tts?.language = Locale.getDefault() }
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
