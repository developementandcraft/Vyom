package com.vyom.agent

import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService

class VyomVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: android.os.Bundle?): VoiceInteractionSession =
        VyomVoiceInteractionSession(this)
}
