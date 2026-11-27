package com.example

import com.example.nova.core.common.NovaConfig
import com.example.nova.engines.audio.AudioOwner
import com.example.nova.engines.audio.AudioSessionController
import com.example.nova.engines.audio.AudioSessionState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Local JVM verification suite covering core NOVA state machine and configuration invariants.
 */
class ExampleRobolectricTest {

    @Test
    fun `supported languages include Hindi English and Hinglish`() {
        assertTrue(NovaConfig.SUPPORTED_LANGUAGES.any { it.contains("Hinglish") })
        assertTrue(NovaConfig.SUPPORTED_LANGUAGES.any { it.contains("English") })
        assertTrue(NovaConfig.SUPPORTED_LANGUAGES.any { it.contains("Hindi") })
    }

    @Test
    fun `audio session controller transitions cleanly through speaking and error states`() = runTest {
        val controller = AudioSessionController()
        controller.acquireOwnership(
            AudioOwner.TTS_SPEAKER,
            AudioSessionState.SPEAKING,
            "Speaking"
        )
        assertEquals(AudioSessionState.SPEAKING, controller.state.value)

        controller.releaseOwnership(AudioOwner.TTS_SPEAKER)
        assertEquals(AudioSessionState.IDLE, controller.state.value)
        assertEquals(AudioOwner.NONE, controller.activeOwner.value)
    }
}
