package com.vyom.agent

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object GeminiClient {

    const val DEFAULT_MODEL = "gemini-3.5-flash-lite"

    private const val SYSTEM_PROMPT = """
You are Vyom, a helpful Android voice phone-control AI agent.
The user speaks in Hindi, English, or Hinglish.
Respond ONLY with a single valid JSON object (no markdown fences, no extra text).

Supported actions:
- {"action":"speak","reply":"<short Hindi/Hinglish answer describing screen or confirming>"}
- {"action":"tap","x":540,"y":1200,"reply":"Tap kar raha hoon"}
- {"action":"click_text","text":"WhatsApp","reply":"WhatsApp khol raha hoon"}
- {"action":"type","text":"Hello","reply":"Type kar raha hoon"}
- {"action":"scroll","direction":"down","reply":"Neeche scroll kar raha hoon"} (or "up")
- {"action":"swipe","x1":540,"y1":1600,"x2":540,"y2":500,"reply":"Swipe kar raha hoon"}
- {"action":"global","name":"back","reply":"Peeche ja raha hoon"} (back|home|recents|notifications|quick_settings)
- {"action":"open_app","name":"YouTube","reply":"YouTube khol raha hoon"}
- {"action":"settings","type":"wifi","reply":"Wi-Fi settings khol raha hoon"} (main|wifi|bluetooth|display|sound|battery|accessibility)
- {"action":"call","number":"9876543210","reply":"Dialer khol raha hoon, call button daba do"}

Safety rules:
- Never type passwords, PINs, OTPs, or execute UPI/bank payments. If asked, return action="speak" asking the user to do it manually.
- Keep "reply" short (1 sentence) in simple Hinglish/Hindi.
"""

    fun decideAction(
        apiKey: String,
        model: String,
        userCommand: String,
        screenText: String
    ): JSONObject {
        val safeModel = model.trim().ifEmpty { DEFAULT_MODEL }
        val urlStr =
            "https://generativelanguage.googleapis.com/v1beta/models/$safeModel:generateContent?key=$apiKey"
        val url = URL(urlStr)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            connectTimeout = 15000
            readTimeout = 20000
            doOutput = true
        }

        val promptText = buildString {
            append(SYSTEM_PROMPT)
            append("\n\nUser command: ").append(userCommand)
            append("\n\nCurrent screen elements:\n").append(screenText)
        }

        val body = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", promptText))
                    )
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.1)
                    put("responseMimeType", "application/json")
                }
            )
        }

        OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val responseStr = BufferedReader(InputStreamReader(stream)).use { it.readText() }

        if (code !in 200..299) {
            throw RuntimeException("API Error $code: $responseStr")
        }

        val json = JSONObject(responseStr)
        val rawText = json
            .getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
            .trim()

        val cleaned = rawText
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        return JSONObject(cleaned)
    }
}
