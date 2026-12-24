package com.vyom.agent

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONObject

object VyomActionExecutor {

    fun execute(
        json: JSONObject,
        service: VyomAccessibilityService?,
        context: Context? = null
    ): Boolean {
        val action = json.optString("action", "speak")
        if (service == null && action !in listOf(
                "speak", "settings", "call", "open_app", "youtube_search", "whatsapp_message"
            )
        ) {
            return false
        }

        return when (action) {
            "speak" -> true
            "tap" -> service?.tap(
                json.optDouble("x", 0.0).toFloat(),
                json.optDouble("y", 0.0).toFloat()
            ) ?: false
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
            "settings" -> service?.openSettings(json.optString("type", "main"))
                ?: openSettings(context, json.optString("type", "main"))
            "call" -> service?.openDialer(json.optString("number")) ?: false
            "youtube_search" -> searchYouTube(service ?: context, json.optString("query"))
            "whatsapp_message" -> shareWhatsAppMessage(
                service ?: context,
                json.optString("message")
            )
            else -> false
        }
    }

    private fun openSettings(context: Context?, type: String): Boolean {
        context ?: return false
        val panelAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (type.lowercase()) {
                "wifi" -> Settings.Panel.ACTION_WIFI
                "bluetooth" -> Settings.Panel.ACTION_BLUETOOTH
                else -> null
            }
        } else {
            null
        }
        val settingsAction = when (type.lowercase()) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return launchActivity(context, panelAction ?: settingsAction)
            .let { launched ->
                if (launched || panelAction == null) launched
                else launchActivity(context, settingsAction)
            }
    }

    private fun searchYouTube(context: Context?, query: String): Boolean {
        context ?: return false
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return false
        val url = Uri.parse(
            "https://www.youtube.com/results?search_query=${Uri.encode(cleanQuery)}"
        )
        val youtubeIntent = Intent(Intent.ACTION_VIEW, url)
            .setPackage("com.google.android.youtube")
        return launchActivity(context, youtubeIntent) ||
            launchActivity(context, Intent(Intent.ACTION_VIEW, url))
    }

    private fun shareWhatsAppMessage(context: Context?, message: String): Boolean {
        context ?: return false
        val cleanMessage = message.trim()
        if (cleanMessage.isEmpty()) return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, cleanMessage)
            setPackage("com.whatsapp")
        }
        return launchActivity(context, intent)
    }

    private fun launchActivity(context: Context, action: String): Boolean =
        launchActivity(context, Intent(action))

    private fun launchActivity(context: Context, intent: Intent): Boolean = try {
        if (context !is android.app.Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (_: android.content.ActivityNotFoundException) {
        false
    }
}
