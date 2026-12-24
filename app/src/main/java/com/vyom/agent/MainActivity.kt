package com.vyom.agent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView
    private lateinit var etApiKey: EditText
    private lateinit var etModel: EditText
    private lateinit var etCommand: EditText

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null

    private val prefs by lazy { getSharedPreferences("vyom_prefs", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvServiceStatus)
        tvLog = findViewById(R.id.tvLog)
        etApiKey = findViewById(R.id.etApiKey)
        etModel = findViewById(R.id.etModel)
        etCommand = findViewById(R.id.etCommand)

        etApiKey.setText(prefs.getString("api_key", ""))
        etModel.setText(prefs.getString("model", "gemini-2.5-flash"))

        tts = TextToSpeech(this, this)

        findViewById<Button>(R.id.btnEnableAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnSaveKey).setOnClickListener {
            prefs.edit()
                .putString("api_key", etApiKey.text.toString().trim())
                .putString("model", etModel.text.toString().trim().ifEmpty { "gemini-2.5-flash" })
                .apply()
            log("API Key aur model save ho gaya!")
            speak("API key save ho gayi.")
        }

        findViewById<Button>(R.id.btnSpeak).setOnClickListener {
            startVoiceInput()
        }

        findViewById<Button>(R.id.btnRun).setOnClickListener {
            val cmd = etCommand.text.toString().trim()
            if (cmd.isNotEmpty()) {
                executeCommand(cmd)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateServiceStatus()
    }

    private fun updateServiceStatus() {
        val active = VyomAccessibilityService.instance != null
        if (active) {
            tvStatus.text = "Accessibility Service: CHALU HAI"
            tvStatus.setTextColor(0xFF34D399.toInt())
        } else {
            tvStatus.text = "Accessibility Service: Band hai (upar button se ON karo)"
            tvStatus.setTextColor(0xFFFBBF24.toInt())
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val hi = Locale("hi", "IN")
            val res = tts?.setLanguage(hi)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale.US)
            }
        }
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vyom_tts")
    }

    private fun log(msg: String) {
        runOnUiThread { tvLog.text = msg }
    }

    private fun startVoiceInput() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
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
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    log("Samajh raha hoon...")
                }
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
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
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
        val apiKey = prefs.getString("api_key", "").orEmpty().trim()
        val model = prefs.getString("model", "gemini-2.5-flash").orEmpty().trim()
        if (apiKey.isEmpty()) {
            val msg = "Pehle apni free Gemini API key paste karke Save karo."
            log(msg)
            speak(msg)
            return
        }

        val service = VyomAccessibilityService.instance
        val screenData = service?.dumpScreenElements() ?: "Accessibility Service OFF"
        log("Soch raha hoon: \"$command\"...")

        thread {
            try {
                val actionJson = GeminiClient.decideAction(apiKey, model, command, screenData)
                runOnUiThread { applyAction(actionJson, service) }
            } catch (e: Exception) {
                log("Error: ${e.message}")
                speak("Kuch error aayi hai.")
            }
        }
    }

    private fun applyAction(json: JSONObject, service: VyomAccessibilityService?) {
        val action = json.optString("action", "speak")
        val reply = json.optString("reply", "Ho gaya.")

        if (service == null && action !in listOf("speak", "settings", "call", "open_app")) {
            val msg = "Is kaam ke liye pehle Accessibility Service ON karo."
            log(msg)
            speak(msg)
            return
        }

        val ok = when (action) {
            "speak" -> true
            "tap" -> service?.tap(json.optDouble("x", 0.0).toFloat(), json.optDouble("y", 0.0).toFloat()) ?: false
            "click_text" -> service?.clickByText(json.optString("text")) ?: false
            "type" -> service?.typeText(json.optString("text")) ?: false
            "scroll" -> service?.scroll(json.optString("direction", "down")) ?: false
            "swipe" -> service?.swipe(
                json.optDouble("x1", 540.0).toFloat(),
                json.optDouble("y1", 1500.0).toFloat(),
                json.optDouble("x2", 540.0).toFloat(),
                json.optDouble("y2", 500.0).toFloat()
            ) ?: false
            "global" -> service?.doGlobal(json.optString("name")) ?: false
            "open_app" -> service?.openAppByName(json.optString("name")) ?: false
            "settings" -> service?.openSettings(json.optString("type", "main")) ?: false
            "call" -> service?.openDialer(json.optString("number")) ?: false
            else -> false
        }

        val status = if (ok) "Done" else "Action fail ho gaya"
        log("Vyom ($action - $status): $reply\n\nJSON: $json")
        speak(reply)
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        tts?.shutdown()
        super.onDestroy()
    }
}
