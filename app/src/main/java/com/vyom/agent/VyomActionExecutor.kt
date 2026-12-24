package com.vyom.agent

import org.json.JSONObject

object VyomActionExecutor {

    fun execute(json: JSONObject, service: VyomAccessibilityService?): Boolean {
        val action = json.optString("action", "speak")
        if (service == null && action !in listOf("speak", "settings", "call", "open_app")) {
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
            "settings" -> service?.openSettings(json.optString("type", "main")) ?: false
            "call" -> service?.openDialer(json.optString("number")) ?: false
            else -> false
        }
    }
}
