package com.example.core.audio

import java.util.Locale

enum class VoiceCommand {
    PAUSE,
    RESUME,
    REPEAT,
    SUMMARIZE_SCENE
}

object VoiceCommandParser {
    fun parse(transcript: String): VoiceCommand? {
        val normalized = transcript
            .lowercase(Locale.ROOT)
            .filter { it.isLetterOrDigit() || it.isWhitespace() }
            .trim()
            .replace(Regex("\\s+"), " ")

        return when (normalized) {
            "pause", "pause assistance" -> VoiceCommand.PAUSE
            "resume", "resume assistance", "start assistance" -> VoiceCommand.RESUME
            "repeat", "repeat alert", "repeat last alert" -> VoiceCommand.REPEAT
            "summarize scene", "scene summary", "describe scene", "what do you see" ->
                VoiceCommand.SUMMARIZE_SCENE
            else -> null
        }
    }
}
