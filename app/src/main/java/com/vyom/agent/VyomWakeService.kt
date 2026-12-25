package com.vyom.agent

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class VyomWakeService : Service(), RecognitionListener, TextToSpeech.OnInitListener {

    companion object {
        const val ACTION_STOP = "com.vyom.agent.action.STOP_WAKE"
        const val DEFAULT_MODEL = OpenRouterClient.DEFAULT_MODEL
        @Volatile
        var isRunning = false
            private set

        private const val CHANNEL_ID = "vyom_wake_word"
        private const val NOTIFICATION_ID = 47
        private const val TAG = "VyomWakeService"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var recognitionActive = false
    private var waitingForCommand = false
    private val commandTimeout = Runnable {
        waitingForCommand = false
    }
    private val restartListening = Runnable { startListening() }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        tts = TextToSpeech(this, this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        VyomAccessibilityService.instance?.showOrb()

        if (speechRecognizer == null) {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                Log.e(TAG, "No speech recognition service is available.")
                stopSelf()
                return START_NOT_STICKY
            }
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(this@VyomWakeService)
            }
            startListening()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("hi", "IN"))
            if (result == TextToSpeech.LANG_MISSING_DATA ||
                result == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                tts?.setLanguage(Locale.US)
            }
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    resumeListeningAfterSpeech()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    resumeListeningAfterSpeech()
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    resumeListeningAfterSpeech()
                }
            })
        }
    }

    private fun startListening() {
        if (!isRunning || recognitionActive) return
        val recognizer = speechRecognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        try {
            recognitionActive = true
            recognizer.startListening(intent)
        } catch (e: RuntimeException) {
            recognitionActive = false
            Log.e(TAG, "Could not start speech recognition.", e)
            scheduleListeningRestart(1500)
        }
    }

    private fun scheduleListeningRestart(delayMs: Long = 600) {
        handler.removeCallbacks(restartListening)
        handler.postDelayed(restartListening, delayMs)
    }

    private fun resumeListeningAfterSpeech() {
        handler.post {
            scheduleListeningRestart(500)
        }
    }

    private fun onRecognizedSpeech(text: String): Boolean {
        val wakeWord = Regex(
            "(?i)(?<![\\p{L}\\p{N}])(?:vyom|viyom)(?![\\p{L}\\p{N}])|व्योम"
        )
        val matches = wakeWord.findAll(text).toList()

        if (!waitingForCommand && matches.isEmpty()) return true

        handler.removeCallbacks(commandTimeout)
        if (matches.isNotEmpty()) {
            val command = buildString {
                var previousEnd = 0
                matches.forEach { match ->
                    append(text.substring(previousEnd, match.range.first))
                    previousEnd = match.range.last + 1
                }
                append(text.substring(previousEnd))
            }
                .replace(
                    Regex("(?i)(^|\\s)(hey|hello|ok|okay|hi)(?=\\s|$)"),
                    " "
                )
                .replace(Regex("(?i)(^|\\s)(?:ही|हे)(?=\\s|$)"), " ")
                .replace(Regex("\\s+"), " ")
                .trim(' ', ',', '.', '!', '?', ':')
            waitingForCommand = true
            WavyOrbView.setListening(false)
            if (command.isNotEmpty()) {
                waitingForCommand = false
                executeCommand(command)
            } else {
                val result = tts?.speak(
                    "Haan, boliye.",
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "vyom_prompt"
                )
                handler.postDelayed(commandTimeout, 12_000)
                if (result == TextToSpeech.ERROR || tts == null) {
                    scheduleListeningRestart(800)
                }
            }
            return false
        } else {
            waitingForCommand = false
            VyomAccessibilityService.instance?.showOrb()
            executeCommand(text)
            return false
        }
    }

    private fun executeCommand(command: String) {
        val localAction = OpenRouterClient.routeKnownCommand(command)
        val apiKey = if (localAction == null) {
            try {
                ApiKeyStore.get(this).trim()
            } catch (e: Exception) {
                Log.e(TAG, "Could not read the encrypted OpenRouter key.", e)
                speakAndResume("OpenRouter key nahi padh paya. App settings mein dobara save karein.")
                return
            }
        } else {
            ""
        }
        if (localAction == null && apiKey.isEmpty()) {
            speakAndResume("OpenRouter API key nahi mili. App ke settings gear se key save karein.")
            return
        }

        val screen = if (localAction == null && OpenRouterClient.shouldReadScreen(command)) {
            VyomAccessibilityService.instance?.dumpScreenElements() ?: "Accessibility Service OFF"
        } else {
            ""
        }
        Thread {
            try {
                val history = ChatMemory(this).use { it.contextFor(command) }
                val action = localAction
                    ?: OpenRouterClient.decideAction(
                        apiKey,
                        DEFAULT_MODEL,
                        command,
                        screen,
                        history
                    )
                handler.post {
                    val success = VyomActionExecutor.execute(
                        action,
                        VyomAccessibilityService.instance,
                        this
                    )
                    val reply = OpenRouterClient.cleanReply(action.optString("reply", "Ho gaya."))
                    val spokenReply = if (success) reply else "Yeh action nahi ho paya."
                    val memoryReply = OpenRouterClient.cleanReply(
                        action.optString("memory_reply", spokenReply)
                    )
                    ChatMemory(this).use { it.remember(command, memoryReply) }
                    speakAndResume(spokenReply)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Command failed.", e)
                handler.post {
                    speakAndResume("Kuch error aayi hai. Dobara koshish karein.")
                }
            }
        }.start()
    }

    private fun speakAndResume(text: String) {
        handler.removeCallbacks(commandTimeout)
        if (tts?.isSpeaking == true) tts?.stop()
        val accepted = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vyom_reply")
        if (accepted == TextToSpeech.ERROR || tts == null) {
            scheduleListeningRestart(900)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Vyom wake word",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shown while Vyom is listening for its wake word."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, VyomWakeService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openPendingIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Vyom is listening")
            .setContentText("Microphone active — say “Vyom” to wake")
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Stop listening", stopPendingIntent)
            .build()
    }

    override fun onReadyForSpeech(params: Bundle?) {
        WavyOrbView.setListening(true)
    }
    override fun onBeginningOfSpeech() {
        WavyOrbView.setListening(true)
    }

    override fun onRmsChanged(rmsdB: Float) {
        WavyOrbView.setListening(true)
    }

    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() {
        WavyOrbView.setListening(false)
    }

    override fun onError(error: Int) {
        recognitionActive = false
        WavyOrbView.setListening(false)
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            Log.e(TAG, "Microphone permission was revoked.")
            stopSelf()
            return
        }
        scheduleListeningRestart(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1200 else 700)
    }

    override fun onResults(results: Bundle?) {
        recognitionActive = false
        WavyOrbView.setListening(false)
        val text = results
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            .orEmpty()
        if (text.isNotBlank()) {
            if (onRecognizedSpeech(text)) scheduleListeningRestart()
        } else {
            scheduleListeningRestart()
        }
    }

    override fun onPartialResults(partialResults: Bundle?) = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit

    override fun onDestroy() {
        isRunning = false
        WavyOrbView.setListening(false)
        handler.removeCallbacksAndMessages(null)
        speechRecognizer?.destroy()
        speechRecognizer = null
        tts?.shutdown()
        tts = null
        VyomAccessibilityService.instance?.hideOrb()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
