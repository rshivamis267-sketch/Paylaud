package com.shiva.payloud

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PayLoudService : NotificationListenerService(), TextToSpeech.OnInitListener {

    companion object {
        const val ACTION_TEST_ALERT = "com.shiva.payloud.TEST_ALERT"
        const val ACTION_HISTORY_UPDATED = "com.shiva.payloud.HISTORY_UPDATED"
    }

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var lastKey = ""
    private var lastTime = 0L

    private val testReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_TEST_ALERT) {
                val now = Date()
                val testRecord = PaymentRecord(
                    id = System.currentTimeMillis(),
                    type = "CREDIT",
                    amount = 100.0,
                    formattedAmount = "100",
                    partyName = "Shiva Mishra",
                    appName = "PayLoud Test",
                    timeText = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(now),
                    dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(now),
                    monthKey = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(now)
                )
                handleRecord(testRecord, saveToHistory = false)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this, "com.google.android.tts")
        val filter = IntentFilter(ACTION_TEST_ALERT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(testReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(testReceiver, filter)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("hi", "IN"))
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale("en", "IN"))
            }
            tts?.setSpeechRate(0.95f)
            isTtsReady = true
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (!PaymentStore.isServiceActive(this)) return

        val pkg = sbn?.packageName ?: return
        val extras = sbn.notification?.extras ?: return

        val title = extras.getCharSequence("android.title")?.toString() ?: ""
        val text = extras.getCharSequence("android.text")?.toString() ?: ""
        val bigText = extras.getCharSequence("android.bigText")?.toString() ?: text

        val record = PaymentParser.parse(pkg, title, bigText) ?: return

        // 20 second duplicate filter (UPI App + Bank SMS clash rokne ke liye)
        val currentKey = "${record.type}_${record.formattedAmount}"
        val now = System.currentTimeMillis()
        if (currentKey == lastKey && (now - lastTime) < 20_000L) {
            return
        }
        lastKey = currentKey
        lastTime = now

        handleRecord(record, saveToHistory = true)
    }

    private fun handleRecord(record: PaymentRecord, saveToHistory: Boolean) {
        if (saveToHistory) {
            PaymentStore.addRecord(this, record)
            sendBroadcast(Intent(ACTION_HISTORY_UPDATED).setPackage(packageName))
        }

        // Voice sirf paisa aane (CREDIT) par bolega, kharch (DEBIT) par nahi
        if (record.type != "CREDIT" || !isTtsReady) return

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PayLoud::VoiceLock")
        wakeLock.acquire(7000L)

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val originalVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val targetVol = (maxVol * 0.90).toInt()

        val shouldBoost = PaymentStore.isAutoBoostEnabled(this) && originalVol < targetVol
        if (shouldBoost) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
        }

        val speechText = if (record.partyName.isNotEmpty()) {
            "${record.appName} पर ${record.partyName} से ${record.formattedAmount} रुपये प्राप्त हुए।"
        } else {
            "${record.appName} पर ${record.formattedAmount} रुपये प्राप्त हुए।"
        }

        val utteranceId = "PAYLOUD_${System.currentTimeMillis()}"
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                restoreAudioAndWakeLock(shouldBoost, audioManager, originalVol, wakeLock)
            }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                restoreAudioAndWakeLock(shouldBoost, audioManager, originalVol, wakeLock)
            }
        })

        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
        }
        tts?.speak(speechText, TextToSpeech.QUEUE_ADD, params, utteranceId)
    }

    private fun restoreAudioAndWakeLock(
        boosted: Boolean,
        audioManager: AudioManager,
        originalVol: Int,
        wakeLock: PowerManager.WakeLock
    ) {
        if (boosted) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, originalVol, 0)
        }
        if (wakeLock.isHeld) {
            wakeLock.release()
        }
    }

    override fun onDestroy() {
        unregisterReceiver(testReceiver)
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
