package com.vyom.agent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.app.role.RoleManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tvStatus: TextView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var tvAssistantStatus: TextView
    private lateinit var tvApiStatus: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnToggleWake: Button
    private lateinit var etCommand: EditText

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var requestingWakePermissions = false

    private val assistantRoleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            updateAssistantStatus()
        }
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
        tvAssistantStatus = findViewById(R.id.tvAssistantStatus)
        tvApiStatus = findViewById(R.id.tvApiStatus)
        tvLog = findViewById(R.id.tvLog)
        btnToggleWake = findViewById(R.id.btnToggleWake)
        etCommand = findViewById(R.id.etCommand)

        findViewById<ImageView>(R.id.ivLogo).setImageResource(R.drawable.ic_vyom_logo)

        tts = TextToSpeech(this, this)

        findViewById<Button>(R.id.btnEnableAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnDefaultAssistant).setOnClickListener {
            requestAssistantRole()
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

        findViewById<Button>(R.id.btnClearMemory).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Forget conversation?")
                .setMessage("Vyom will delete its saved conversation context from this device.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Forget") { _, _ ->
                    ChatMemory(this).use { it.clear() }
                    log("Saved conversation memory cleared.")
                }
                .show()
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
        updateAssistantStatus()
        updateApiStatus()
    }

    private fun updateApiStatus() {
        val configured = BuildConfig.GEMINI_API_KEY.isNotBlank()
        tvApiStatus.text = if (configured) {
            "Gemini ready · ${VyomWakeService.DEFAULT_MODEL}"
        } else {
            "No Gemini key in this build · add it to .env and rebuild"
        }
        tvApiStatus.setTextColor(if (configured) 0xFF72E0C0.toInt() else 0xFFF2C879.toInt())
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            try {
                startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
            } catch (_: Exception) {
                log("Is Android version mein default assistant role available nahi hai.")
            }
            return
        }
        val roleManager = getSystemService(RoleManager::class.java)
        if (roleManager == null || !roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            log("Is device par Android Assistant role available nahi hai.")
            return
        }
        if (roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
            log("Vyom pehle se default assistant hai.")
            return
        }
        assistantRoleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
    }

    private fun updateAssistantStatus() {
        val isDefault = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            getSystemService(RoleManager::class.java)
                ?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
        tvAssistantStatus.text = if (isDefault) {
            "Vyom is your default assistant"
        } else {
            "Optional: set Vyom as your device assistant"
        }
        tvAssistantStatus.setTextColor(
            if (isDefault) 0xFF72E0C0.toInt() else 0xFFB7C1DB.toInt()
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
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (localAction == null && apiKey.isEmpty()) {
            val message = "Gemini API key nahi mili. Project root ki .env file mein GEMINI_API_KEY set karke app dobara build karein."
            log(message)
            speak(message)
            return
        }

        val service = VyomAccessibilityService.instance
        val screenData = if (localAction == null && GeminiClient.shouldReadScreen(command)) {
            service?.dumpScreenElements() ?: "Accessibility Service OFF"
        } else {
            ""
        }
        log("Soch raha hoon: \"$command\"...")

        thread {
            try {
                val history = ChatMemory(this).use { it.recentMessages() }
                val actionJson = localAction
                    ?: GeminiClient.decideAction(
                        apiKey,
                        VyomWakeService.DEFAULT_MODEL,
                        command,
                        screenData,
                        history
                    )
                runOnUiThread { applyAction(actionJson, service, command) }
            } catch (e: Exception) {
                runOnUiThread {
                    log("Error: ${e.message}")
                    speak("Kuch error aayi hai.")
                }
            }
        }
    }

    private fun applyAction(
        json: JSONObject,
        service: VyomAccessibilityService?,
        command: String
    ) {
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
        val memoryReply = json.optString("memory_reply", reply)
        ChatMemory(this).use { it.remember(command, memoryReply) }
        val sources = json.optJSONArray("sources")
        val sourceText = if (sources != null && sources.length() > 0) {
            buildString {
                append("\n\nSources:")
                for (index in 0 until sources.length()) {
                    val source = sources.optJSONObject(index) ?: continue
                    append("\n• ").append(source.optString("title"))
                    append("\n  ").append(source.optString("uri"))
                }
            }
        } else {
            ""
        }
        log("Vyom ($action - $status): $reply$sourceText")
        speak(reply)
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        tts?.shutdown()
        super.onDestroy()
    }
}
