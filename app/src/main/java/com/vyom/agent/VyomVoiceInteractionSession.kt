package com.vyom.agent

import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.util.Log
import androidx.core.content.ContextCompat

class VyomVoiceInteractionSession(context: android.content.Context) :
    VoiceInteractionSession(context) {

    private val appContext = context.applicationContext

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        try {
            ContextCompat.startForegroundService(
                appContext,
                android.content.Intent(appContext, VyomWakeService::class.java)
            )
        } catch (e: Exception) {
            Log.e("VyomAssistant", "Could not start the listening service.", e)
        } finally {
            finish()
        }
    }
}
