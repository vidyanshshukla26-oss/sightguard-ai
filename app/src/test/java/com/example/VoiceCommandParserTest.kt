package com.example

import com.example.core.audio.VoiceCommand
import com.example.core.audio.VoiceCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceCommandParserTest {
    @Test
    fun `parses supported commands despite case and punctuation`() {
        assertEquals(VoiceCommand.PAUSE, VoiceCommandParser.parse("Pause assistance!"))
        assertEquals(VoiceCommand.RESUME, VoiceCommandParser.parse("START assistance."))
        assertEquals(VoiceCommand.REPEAT, VoiceCommandParser.parse("Repeat last alert"))
        assertEquals(VoiceCommand.SUMMARIZE_SCENE, VoiceCommandParser.parse("What do you see?"))
    }

    @Test
    fun `does not trigger commands from unrelated or negated phrases`() {
        assertNull(VoiceCommandParser.parse("please do not pause"))
        assertNull(VoiceCommandParser.parse("resume the tutorial"))
        assertNull(VoiceCommandParser.parse(""))
    }
}
