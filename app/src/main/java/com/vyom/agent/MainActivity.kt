package com.vyom.agent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tvStatus: TextView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnToggleWake: Button
    private lateinit var etApiKey: EditText
    private lateinit var etModel: EditText
    private lateinit var etCommand: EditText

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var requestingWakePermissions = false

    private val prefs by lazy { getSharedPreferences("vyom_prefs", MODE_PRIVATE) }
    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val microphoneGranted =
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            val notificationsGranted = Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            if (microphoneGranted && (!requestingWakePermissions || notificationsGranted)) {
                if (requestingWakePermissions) {
                    startWakeService()
                } else {
                    startVoiceInput()
                }
            } else {
                log("Wake word ke liye microphone aur notification permissions allow karein.")
                updateWakeStatus()
            }
            requestingWakePermissions = false
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvServiceStatus)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)
        tvLog = findViewById(R.id.tvLog)
        btnToggleWake = findViewById(R.id.btnToggleWake)
        etApiKey = findViewById(R.id.etApiKey)
        etModel = findViewById(R.id.etModel)
        etCommand = findViewById(R.id.etCommand)

        etApiKey.setText(prefs.getString("api_key", ""))
        val savedModel = prefs.getString("model", null)
        val model = if (savedModel == "gemini-2.5-flash") {
            VyomWakeService.DEFAULT_MODEL.also {
                prefs.edit().putString("model", it).apply()
            }
        } else {
            savedModel ?: VyomWakeService.DEFAULT_MODEL
        }
        etModel.setText(model)

        tts = TextToSpeech(this, this)

        findViewById<Button>(R.id.btnEnableAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnSaveKey).setOnClickListener {
            prefs.edit()
                .putString("api_key", etApiKey.text.toString().trim())
                .putString(
                    "model",
                    etModel.text.toString().trim().ifEmpty { VyomWakeService.DEFAULT_MODEL }
                )
                .apply()
            log("Gemini connection saved.")
            speak("API key save ho gayi.")
        }

        btnToggleWake.setOnClickListener {
            if (VyomWakeService.isRunning) {
                stopService(Intent(this, VyomWakeService::class.java))
                log("Wake word listening band kar di.")
                showWakeStatus(false)
            } else {
                requestWakePermissions()
            }
        }

        findViewById<Button>(R.id.btnSpeak).setOnClickListener {
            startVoiceInput()
        }

        findViewById<Button>(R.id.btnRun).setOnClickListener {
            val command = etCommand.text.toString().trim()
            if (command.isNotEmpty()) executeCommand(command)
        }
    }

    override fun onResume() {
        super.onResume()
        updateWakeStatus()
        val accessibilityEnabled = VyomAccessibilityService.instance != null
        tvAccessibilityStatus.text = if (accessibilityEnabled) {
            "Screen access on · floating orb ready"
        } else {
            "Screen access off · enable it for the orb and controls"
        }
        tvAccessibilityStatus.setTextColor(
            if (accessibilityEnabled) 0xFF72E0C0.toInt() else 0xFFB7C1DB.toInt()
        )
    }

    private fun updateWakeStatus() {
        showWakeStatus(VyomWakeService.isRunning)
    }

    private fun showWakeStatus(listening: Boolean) {
        tvStatus.text = if (listening) "WAKE WORD LISTENING" else "WAKE WORD OFF"
        tvStatus.setTextColor(if (listening) 0xFF72E0C0.toInt() else 0xFFB7C1DB.toInt())
        btnToggleWake.text = if (listening) "Stop listening" else "Start wake word"
    }

    private fun requestWakePermissions() {
        val permissions = buildList {
            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (permissions.isEmpty()) {
            startWakeService()
        } else {
            requestingWakePermissions = true
            permissionLauncher.launch(permissions.toTypedArray())
        }
    }

    private fun startWakeService() {
        try {
            ContextCompat.startForegroundService(
                this,
                Intent(this, VyomWakeService::class.java)
            )
            log("Listening for “Vyom”. Say the wake word, then your command.")
            showWakeStatus(true)
        } catch (e: Exception) {
            log("Wake word service start nahi hui: ${e.message}")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("hi", "IN"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale.US)
            }
        }
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vyom_tts")
    }

    private fun log(message: String) {
        tvLog.text = message
    }

    private fun startVoiceInput() {
        if (VyomWakeService.isRunning) {
            log("Wake word listening chalu hai. “Vyom” bolkar command dein, ya pehle listening stop karein.")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestingWakePermissions = false
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            log("Is phone par SpeechRecognizer available nahi hai.")
            return
        }

        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    log("Sun raha hoon... Bolo!")
                }

                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit

                override fun onError(error: Int) {
                    log("Voice error ($error). Dobara try karo.")
                }

                override fun onResults(results: Bundle?) {
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (text.isNotEmpty()) {
                        etCommand.setText(text)
                        executeCommand(text)
                    } else {
                        log("Kuch sunai nahi diya.")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Vyom ko bolo...")
        }
        speechRecognizer?.startListening(intent)
    }

    private fun executeCommand(command: String) {
        val localAction = GeminiClient.routeKnownCommand(command)
        val apiKey = prefs.getString("api_key", "").orEmpty().trim()
        val model = prefs.getString("model", VyomWakeService.DEFAULT_MODEL).orEmpty().trim()
            .ifEmpty { VyomWakeService.DEFAULT_MODEL }
        if (localAction == null && apiKey.isEmpty()) {
            val message = "Pehle apni free Gemini API key paste karke Save karo."
            log(message)
            speak(message)
            return
        }

        val service = VyomAccessibilityService.instance
        val screenData = if (localAction == null) {
            service?.dumpScreenElements() ?: "Accessibility Service OFF"
        } else {
            ""
        }
        log("Soch raha hoon: \"$command\"...")

        thread {
            try {
                val actionJson = localAction
                    ?: GeminiClient.decideAction(apiKey, model, command, screenData)
                runOnUiThread { applyAction(actionJson, service) }
            } catch (e: Exception) {
                runOnUiThread {
                    log("Error: ${e.message}")
                    speak("Kuch error aayi hai.")
                }
            }
        }
    }

    private fun applyAction(json: JSONObject, service: VyomAccessibilityService?) {
        val action = json.optString("action", "speak")
        val reply = json.optString("reply", "Ho gaya.")
        val success = VyomActionExecutor.execute(json, service, this)
        if (!success && service == null &&
            action !in listOf(
                "speak", "settings", "call", "open_app", "youtube_search", "whatsapp_message"
            )
        ) {
            val message = "Is kaam ke liye pehle Accessibility Service ON karo."
            log(message)
            speak(message)
            return
        }

        val status = if (success) "Done" else "Action fail ho gaya"
        log("Vyom ($action - $status): $reply\n\nJSON: $json")
        speak(reply)
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        tts?.shutdown()
        super.onDestroy()
    }
}
