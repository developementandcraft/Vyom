package com.vyom.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class VyomAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: VyomAccessibilityService? = null
    }

    private var orbOverlay: LinearLayout? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        if (VyomWakeService.isRunning) showOrb()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Screen changes are read on demand when a command runs.
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        hideOrb()
        super.onDestroy()
        instance = null
    }

    fun showOrb() {
        if (orbOverlay != null) return
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val size = (resources.displayMetrics.density * 72).toInt()
        val orb = WavyOrbView(this).apply {
            layoutParams = LinearLayout.LayoutParams(size, size)
        }
        val label = TextView(this).apply {
            text = "V Y O M"
            textSize = 11f
            letterSpacing = 0.16f
            setTextColor(0xFFE8E6FF.toInt())
            gravity = Gravity.CENTER
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(orb)
            addView(
                label,
                LinearLayout.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            val margin = (resources.displayMetrics.density * 16).toInt()
            x = margin
            y = (resources.displayMetrics.density * 72).toInt()
        }
        windowManager.addView(container, params)
        orbOverlay = container
    }

    fun hideOrb() {
        val overlay = orbOverlay ?: return
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager.removeView(overlay)
        orbOverlay = null
    }

    fun dumpScreenElements(maxItems: Int = 80): String {
        val root = rootInActiveWindow ?: return "Screen empty or inaccessible."
        val items = mutableListOf<String>()
        collectNodes(root, items, maxItems)
        val pkg = root.packageName?.toString() ?: "unknown"
        return "CurrentApp: $pkg\n" + items.joinToString("\n")
    }

    private fun collectNodes(
        node: AccessibilityNodeInfo?,
        out: MutableList<String>,
        maxItems: Int
    ) {
        if (node == null || out.size >= maxItems) return
        if (node.isPassword) {
            out.add("[PASSWORD_FIELD_HIDDEN]")
            return
        }
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val isInteractive = node.isClickable || node.isEditable || node.isScrollable

        if (text.isNotEmpty() || desc.isNotEmpty() || isInteractive) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val cx = rect.centerX()
            val cy = rect.centerY()
            val label = when {
                text.isNotEmpty() -> text
                desc.isNotEmpty() -> desc
                else -> node.className?.toString()?.substringAfterLast('.') ?: "Element"
            }.take(60).replace("\n", " ")

            val tags = mutableListOf<String>()
            if (node.isClickable) tags.add("click")
            if (node.isEditable) tags.add("input")
            if (node.isScrollable) tags.add("scroll")
            val tagStr = if (tags.isNotEmpty()) tags.joinToString(",") else "text"
            out.add("[$tagStr] \"$label\" @($cx,$cy)")
        }

        for (i in 0 until node.childCount) {
            collectNodes(node.getChild(i), out, maxItems)
            if (out.size >= maxItems) break
        }
    }

    fun tap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 80)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    fun clickByText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val matches = root.findAccessibilityNodeInfosByText(query)
        for (node in matches) {
            var current: AccessibilityNodeInfo? = node
            while (current != null) {
                if (current.isClickable) {
                    return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
                current = current.parent
            }
            val rect = Rect()
            node.getBoundsInScreen(rect)
            return tap(rect.centerX().toFloat(), rect.centerY().toFloat())
        }
        return false
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 350): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    fun scroll(direction: String): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels / 2f
        val top = dm.heightPixels * 0.25f
        val bottom = dm.heightPixels * 0.78f
        return if (direction.equals("up", ignoreCase = true)) {
            swipe(cx, top, cx, bottom)
        } else {
            swipe(cx, bottom, cx, top)
        }
    }

    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findEditableNode(root) ?: return false
        if (target.isPassword) return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findEditableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && node.isFocused) return node
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val found = findEditableNode(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    fun doGlobal(actionName: String): Boolean {
        val code = when (actionName.lowercase()) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            else -> return false
        }
        return performGlobalAction(code)
    }

    fun openSettings(type: String): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            val panelAction = when (type.lowercase()) {
                "wifi" -> Settings.Panel.ACTION_WIFI
                "bluetooth" -> Settings.Panel.ACTION_BLUETOOTH
                else -> null
            }
            if (panelAction != null) {
                return try {
                    startActivity(
                        Intent(panelAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    true
                } catch (_: android.content.ActivityNotFoundException) {
                    openSettingsPage(type)
                }
            }
        }
        return openSettingsPage(type)
    }

    private fun openSettingsPage(type: String): Boolean {
        val action = when (type.lowercase()) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try {
            startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openDialer(number: String): Boolean {
        val clean = number.replace(Regex("[^0-9+*#]"), "")
        if (clean.isEmpty()) return false
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openAppByName(name: String): Boolean {
        val pm = packageManager
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launchIntent, 0)
        val lower = name.trim().lowercase()
        val match = apps.asSequence()
            .filter {
                val label = it.loadLabel(pm).toString().trim().lowercase()
                val packageName = it.activityInfo.packageName.lowercase()
                label == lower || label.startsWith("$lower ") ||
                    packageName == lower || packageName.endsWith(".$lower")
            }
            .firstOrNull()
            ?: apps.asSequence()
                .filter {
                    val label = it.loadLabel(pm).toString().trim().lowercase()
                    val packageName = it.activityInfo.packageName.lowercase()
                    val isYoutubeMusic = label.contains("youtube music") ||
                        packageName.contains("music")
                    !isYoutubeMusic &&
                        (label.contains(lower) || packageName.contains(lower))
                }
                .firstOrNull()
            ?: return false
        val intent = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        return true
    }
}
