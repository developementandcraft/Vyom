package com.vyom.agent

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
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
Use the conversation history to resolve short follow-up questions and pronouns. Treat the history as one ongoing conversation.
For factual questions, search the web with Google Search grounding before answering. Prefer current, reliable information and distinguish facts from uncertainty.
For questions or explanations, answer naturally and directly in the user's language. For phone actions, return one valid JSON object with no markdown fences.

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
- {"action":"youtube_search","query":"CarryMinati","reply":"YouTube par search kar raha hoon"}
- {"action":"whatsapp_message","contact":"Rudra Pundir","message":"Hello","reply":"WhatsApp mein contact chuniye aur message bhejne se pehle review karein"}

Safety rules:
- Never type passwords, PINs, OTPs, or execute UPI/bank payments. If asked, return action="speak" asking the user to do it manually.
- For Wi-Fi and Bluetooth, open the Android control panel; never claim the setting changed unless the user confirms it.
- For WhatsApp messages, prepare the message in WhatsApp and let the user choose/confirm the recipient and send it.
- Keep "reply" short (1 sentence) in simple Hinglish/Hindi.
"""

    fun decideAction(
        apiKey: String,
        model: String,
        userCommand: String,
        screenText: String,
        history: List<JSONObject>
    ): JSONObject {
        routeKnownCommand(userCommand)?.let { return it }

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

        val body = JSONObject().apply {
            put("systemInstruction", JSONObject().put(
                "parts",
                JSONArray().put(
                    JSONObject().put(
                        "text",
                        buildString {
                            append(SYSTEM_PROMPT)
                            if (screenText.isNotBlank()) {
                                append("\n\nCurrent screen elements:\n").append(screenText)
                            }
                        }
                    )
                )
            ))
            put("contents", JSONArray().apply {
                history.forEach { message ->
                    val role = message.optString("role")
                    val content = message.optString("content")
                    if (role in listOf("user", "model") && content.isNotBlank()) {
                        put(
                            JSONObject().put("role", role).put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", content))
                            )
                        )
                    }
                }
                put(
                    JSONObject().put("role", "user").put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", userCommand))
                    )
                )
            })
            put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.1)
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
        val candidate = json
            .getJSONArray("candidates")
            .getJSONObject(0)
        val parts = candidate.getJSONObject("content").getJSONArray("parts")
        val rawText = buildString {
            for (index in 0 until parts.length()) {
                val part = parts.optJSONObject(index) ?: continue
                if (part.has("text")) append(part.optString("text"))
            }
        }.trim()

        val cleaned = rawText
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val result = try {
            JSONObject(cleaned)
        } catch (_: org.json.JSONException) {
            JSONObject().put("action", "speak").put("reply", cleaned)
        }
        result.put("memory_reply", rawText)
        result.put("sources", extractSources(candidate))
        return result
    }

    private fun extractSources(candidate: JSONObject): JSONArray {
        val sources = JSONArray()
        val chunks = candidate.optJSONObject("groundingMetadata")
            ?.optJSONArray("groundingChunks")
            ?: return sources
        for (index in 0 until chunks.length()) {
            val web = chunks.optJSONObject(index)?.optJSONObject("web") ?: continue
            val uri = web.optString("uri")
            if (uri.isNotBlank()) {
                sources.put(
                    JSONObject()
                        .put("title", web.optString("title", uri))
                        .put("uri", uri)
                )
            }
        }
        return sources
    }

    internal fun routeKnownCommand(command: String): JSONObject? {
        val text = command.trim()
        val normalized = text.lowercase(Locale.ROOT)

        val youtubeSearch = Regex(
            """(?is)\b(?:youtube|you\s*tube)\b.*?\b(?:search|find)\s+(?:for\s+)?(.+?)\s*$"""
        ).find(text)?.groupValues?.get(1)
            ?: Regex(
                """(?is)\b(?:search|find)\s+(?:for\s+)?(.+?)\s+\b(?:on|in)\s+(?:youtube|you\s*tube)\b"""
            ).find(text)?.groupValues?.get(1)
        if (youtubeSearch != null) {
            val query = youtubeSearch.trim().removeSuffix(".").removeSuffix("!").removeSuffix("?")
                .replace(Regex("(?i)\\s+(?:please|karo|kar do)$"), "")
                .trim()
            if (query.isNotEmpty()) {
                return JSONObject()
                    .put("action", "youtube_search")
                    .put("query", query)
                    .put("reply", "YouTube par $query search kar raha hoon.")
            }
        }

        val whatsappMessage = Regex(
            """(?is)^\s*(?:send|message|text)\s+(.+?)\s+to\s+(.+?)(?:\s+on\s+whats?app)?[.!?]*\s*$"""
        ).find(text)
        if (whatsappMessage != null) {
            val message = whatsappMessage.groupValues[1].trim().trim('"', '\'')
            val contact = whatsappMessage.groupValues[2].trim()
                .replace(Regex("(?i)\\s+on\\s+whats?app$"), "")
                .trim()
            if (message.isNotEmpty() && contact.isNotEmpty()) {
                return JSONObject()
                    .put("action", "whatsapp_message")
                    .put("contact", contact)
                    .put("message", message)
                    .put("reply", "WhatsApp mein $contact chuniye, phir message review karke Send dabaiye.")
            }
        }

        val settingsType = when {
            Regex("""\bwi[\s-]?fi\b""").containsMatchIn(normalized) -> "wifi"
            Regex("""\bbluetooth\b""").containsMatchIn(normalized) -> "bluetooth"
            else -> null
        }
        val asksSettings = Regex(
            """\b(open|show|kholo|khol|settings|turn|switch|enable|disable|on|off|chalu|band)\b"""
        ).containsMatchIn(normalized)
        if (settingsType != null && asksSettings) {
            val label = if (settingsType == "wifi") "Wi-Fi" else "Bluetooth"
            val reply = if (Regex("""\b(turn|switch|enable|disable|on|off|chalu|band)\b""")
                    .containsMatchIn(normalized)
            ) {
                "$label settings khol raha hoon; toggle aap confirm karein."
            } else {
                "$label settings khol raha hoon."
            }
            return JSONObject()
                .put("action", "settings")
                .put("type", settingsType)
                .put("reply", reply)
        }

        return null
    }

    internal fun shouldReadScreen(command: String): Boolean {
        val screenAction = Regex(
            """(?i)\b(open|launch|close|tap|click|press|type|scroll|swipe|back|home|settings|turn|switch|enable|disable|set|take|send|message|call|screen|screenshot|wifi|wi-fi|bluetooth|app|khol|kholo|chalu|band|dabao)\b"""
        )
        return screenAction.containsMatchIn(command)
    }
}
