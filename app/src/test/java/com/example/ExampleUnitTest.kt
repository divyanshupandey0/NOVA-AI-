package com.example

import com.example.nova.core.common.NovaConfig
import com.example.nova.core.database.NovaThemeMode
import com.example.nova.core.database.UserPreferences
import com.example.nova.core.security.KeystoreCryptoManager
import com.example.nova.engines.audio.AudioOwner
import com.example.nova.engines.audio.AudioSessionController
import com.example.nova.engines.audio.AudioSessionState
import com.example.nova.engines.vosk.command.OfflineCommandCategory
import com.example.nova.engines.vosk.command.OfflineVoiceCommandMapper
import com.example.nova.features.home.ORB_BATTERY_SAVER_FPS
import com.example.nova.features.home.ORB_STANDARD_FPS
import com.example.nova.features.home.orbFrameIntervalMs
import com.example.nova.features.home.resolveNovaStatusLabel
import com.example.nova.services.automation.CommandParser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `default voice is Aoede and models are configured`() {
        assertEquals("Aoede", NovaConfig.DEFAULT_VOICE)
        assertTrue(NovaConfig.AVAILABLE_TEXT_MODELS.contains(NovaConfig.DEFAULT_TEXT_MODEL))
        assertTrue(NovaConfig.AVAILABLE_LIVE_MODELS.contains(NovaConfig.DEFAULT_LIVE_MODEL))
        assertEquals(NovaThemeMode.DARK, UserPreferences().themeMode)
        assertFalse(UserPreferences().batterySaverMode)
    }

    @Test
    fun `orb battery saver mode reduces target frame rate and increases frame interval`() {
        assertTrue(ORB_BATTERY_SAVER_FPS < ORB_STANDARD_FPS)
        assertTrue(orbFrameIntervalMs(batterySaverMode = true) > orbFrameIntervalMs(batterySaverMode = false))
    }

    @Test
    fun `resolveNovaStatusLabel maps audio thinking connectivity and error states`() {
        assertEquals(
            "Ready",
            resolveNovaStatusLabel(AudioSessionState.IDLE, isThinking = false, isOnline = true, hasError = false)
        )
        assertEquals(
            "Offline",
            resolveNovaStatusLabel(AudioSessionState.IDLE, isThinking = false, isOnline = false, hasError = false)
        )
        assertEquals(
            "Connecting...",
            resolveNovaStatusLabel(AudioSessionState.CONNECTING_LIVE, isThinking = false, isOnline = true, hasError = false)
        )
        assertEquals(
            "Listening...",
            resolveNovaStatusLabel(AudioSessionState.LISTENING_LIVE, isThinking = false, isOnline = true, hasError = false)
        )
        assertEquals(
            "Listening...",
            resolveNovaStatusLabel(AudioSessionState.LISTENING_OFFLINE, isThinking = false, isOnline = false, hasError = false)
        )
        assertEquals(
            "Thinking...",
            resolveNovaStatusLabel(AudioSessionState.IDLE, isThinking = true, isOnline = true, hasError = false)
        )
        assertEquals(
            "Speaking...",
            resolveNovaStatusLabel(AudioSessionState.SPEAKING, isThinking = false, isOnline = true, hasError = false)
        )
        assertEquals(
            "Error",
            resolveNovaStatusLabel(AudioSessionState.IDLE, isThinking = false, isOnline = true, hasError = true)
        )
    }

    @Test
    fun `audio session controller enforces single mic owner`() = runTest {
        val controller = AudioSessionController()
        var voskReleased = false
        var liveReleased = false

        controller.registerReleaseHandler(AudioOwner.VOSK_OFFLINE) { voskReleased = true }
        controller.registerReleaseHandler(AudioOwner.GEMINI_LIVE) { liveReleased = true }

        controller.acquireOwnership(
            AudioOwner.VOSK_OFFLINE,
            AudioSessionState.LISTENING_OFFLINE,
            "Listening Offline"
        )
        assertEquals(AudioOwner.VOSK_OFFLINE, controller.activeOwner.value)
        assertFalse(voskReleased)

        controller.acquireOwnership(
            AudioOwner.GEMINI_LIVE,
            AudioSessionState.CONNECTING_LIVE,
            "Connecting Live"
        )
        assertTrue(voskReleased)
        assertEquals(AudioOwner.GEMINI_LIVE, controller.activeOwner.value)

        controller.interruptAll("Stopped")
        assertTrue(liveReleased)
        assertEquals(AudioOwner.NONE, controller.activeOwner.value)
        assertEquals(AudioSessionState.IDLE, controller.state.value)
    }

    @Test
    fun `audio session controller mute toggle and amplitude clamping work`() {
        val controller = AudioSessionController()
        assertFalse(controller.isMuted.value)
        assertTrue(controller.toggleMute())
        assertTrue(controller.isMuted.value)
        assertFalse(controller.toggleMute())
        assertFalse(controller.isMuted.value)

        controller.updateAmplitude(2.5f)
        assertEquals(1.0f, controller.amplitude.value, 0.001f)
        controller.updateAmplitude(-1.0f)
        assertEquals(0.0f, controller.amplitude.value, 0.001f)
    }

    @Test
    fun `crypto manager handles empty and fallback roundtrip`() {
        val crypto = KeystoreCryptoManager(
            encodeBase64 = { java.util.Base64.getEncoder().encodeToString(it) },
            decodeBase64 = { java.util.Base64.getDecoder().decode(it) }
        )
        assertEquals("", crypto.encrypt(""))
        assertEquals("", crypto.decrypt(""))
        val encrypted = crypto.encrypt("nova-secret-token")
        assertEquals("nova-secret-token", crypto.decrypt(encrypted))
    }

    @Test
    fun `offline command mapper maps hardware camera media and app actions`() {
        val flashOn = OfflineVoiceCommandMapper.map("Hey NOVA, please turn on the flashlight!")
        assertNotNull(flashOn)
        assertEquals("FLASHLIGHT_ON", flashOn!!.commandId)
        assertEquals(OfflineCommandCategory.HARDWARE, flashOn.category)

        val maxFlash = OfflineVoiceCommandMapper.map("MAX, flashlight on")
        assertNotNull(maxFlash)
        assertEquals("FLASHLIGHT_ON", maxFlash!!.commandId)

        val flashOff = OfflineVoiceCommandMapper.map("Torch off please")
        assertNotNull(flashOff)
        assertEquals("FLASHLIGHT_OFF", flashOff!!.commandId)

        val volUp = OfflineVoiceCommandMapper.map("Volume up")
        assertNotNull(volUp)
        assertEquals("VOLUME_UP", volUp!!.commandId)

        val setVol = OfflineVoiceCommandMapper.map("Set volume to 65 percent")
        assertNotNull(setVol)
        assertEquals("SET_VOLUME", setVol!!.commandId)
        assertEquals("65", setVol.args["percent"])

        val setBright = OfflineVoiceCommandMapper.map("Brightness 50 percent")
        assertNotNull(setBright)
        assertEquals("SET_BRIGHTNESS", setBright!!.commandId)
        assertEquals("50", setBright.args["percent"])

        val volDown = OfflineVoiceCommandMapper.map("Can you lower the volume now")
        assertNotNull(volDown)
        assertEquals("VOLUME_DOWN", volDown!!.commandId)

        val volMute = OfflineVoiceCommandMapper.map("Mute audio")
        assertNotNull(volMute)
        assertEquals("VOLUME_MUTE", volMute!!.commandId)

        val camera = OfflineVoiceCommandMapper.map("Open Camera")
        assertNotNull(camera)
        assertEquals("OPEN_CAMERA", camera!!.commandId)

        val whatsapp = OfflineVoiceCommandMapper.map("Launch WhatsApp")
        assertNotNull(whatsapp)
        assertEquals("OPEN_APP", whatsapp!!.commandId)
        assertEquals("whatsapp", whatsapp.args["app_name"])

        val brightness = OfflineVoiceCommandMapper.map("Increase screen brightness")
        assertNotNull(brightness)
        assertEquals("BRIGHTNESS_UP", brightness!!.commandId)

        val pause = OfflineVoiceCommandMapper.map("Pause music")
        assertNotNull(pause)
        assertEquals("PAUSE_MEDIA", pause!!.commandId)

        val time = OfflineVoiceCommandMapper.map("What time is it?")
        assertNotNull(time)
        assertEquals("TIME_DATE", time!!.commandId)

        val scrollDown = OfflineVoiceCommandMapper.map("scroll down")
        assertNotNull(scrollDown)
        assertEquals("ACCESSIBILITY_SCROLL", scrollDown!!.commandId)
        assertEquals("down", scrollDown.args["direction"])

        val readNotif = OfflineVoiceCommandMapper.map("read my notifications")
        assertNotNull(readNotif)
        assertEquals("READ_NOTIFICATIONS", readNotif!!.commandId)

        val unknown = OfflineVoiceCommandMapper.map("Explain quantum entanglement simply")
        assertNull(unknown)
    }

    @Test
    fun `offline command mapper builds valid Vosk grammar json and catalog`() {
        val grammar = OfflineVoiceCommandMapper.buildVoskGrammarJson()
        assertTrue(grammar.startsWith("["))
        assertTrue(grammar.endsWith("]"))
        assertTrue(grammar.contains("\"flashlight on\""))
        assertTrue(grammar.contains("\"volume up\""))
        assertTrue(grammar.contains("\"open camera\""))
        assertTrue(grammar.contains("\"scroll down\""))
        assertTrue(grammar.contains("\"[unk]\""))

        val catalogIds = OfflineVoiceCommandMapper.supportedCommandCatalog().map { it.commandId }
        assertTrue(catalogIds.containsAll(listOf("FLASHLIGHT_ON", "VOLUME_UP", "OPEN_CAMERA")))
    }

    @Test
    fun `command parser handles core full phone control prompts and multi step workflows`() {
        val flash = CommandParser.parse("MAX, flashlight on")
        assertNotNull(flash)
        assertEquals("FLASHLIGHT_ON", flash!!.commandId)

        val openApp = CommandParser.parse("NOVA, open WhatsApp")
        assertNotNull(openApp)
        assertEquals("OPEN_APP", openApp!!.commandId)
        assertEquals("whatsapp", openApp.args["app_name"])

        val call = CommandParser.parse("NOVA, call Rahul")
        assertNotNull(call)
        assertEquals("CALL_CONTACT", call!!.commandId)
        assertEquals("Rahul", call.args["target"])

        val brightness = CommandParser.parse("NOVA, brightness 50 percent")
        assertNotNull(brightness)
        assertEquals("SET_BRIGHTNESS", brightness!!.commandId)
        assertEquals("50", brightness.args["percent"])

        val volume = CommandParser.parse("NOVA, volume 75 percent")
        assertNotNull(volume)
        assertEquals("SET_VOLUME", volume!!.commandId)
        assertEquals("75", volume.args["percent"])

        val scroll = CommandParser.parse("NOVA, scroll down")
        assertNotNull(scroll)
        assertEquals("ACCESSIBILITY_SCROLL", scroll!!.commandId)
        assertEquals("down", scroll.args["direction"])

        val notifs = CommandParser.parse("NOVA, read my notifications")
        assertNotNull(notifs)
        assertEquals("READ_NOTIFICATIONS", notifs!!.commandId)

        val battery = CommandParser.parse("Check battery status")
        assertNotNull(battery)
        assertEquals("BATTERY_STATUS", battery!!.commandId)

        val storage = CommandParser.parse("Check storage space")
        assertNotNull(storage)
        assertEquals("STORAGE_STATUS", storage!!.commandId)

        val dnd = CommandParser.parse("Turn on do not disturb")
        assertNotNull(dnd)
        assertEquals("TOGGLE_DND", dnd!!.commandId)
        assertEquals("on", dnd.args["state"])

        val rotation = CommandParser.parse("Turn off auto rotate")
        assertNotNull(rotation)
        assertEquals("TOGGLE_ROTATION", rotation!!.commandId)
        assertEquals("off", rotation.args["state"])

        val hotspot = CommandParser.parse("Open hotspot settings")
        assertNotNull(hotspot)
        assertEquals("OPEN_SETTINGS", hotspot!!.commandId)
        assertEquals("hotspot", hotspot.args["section"])

        val tap = CommandParser.parse("Tap Sign In")
        assertNotNull(tap)
        assertEquals("ACCESSIBILITY_TAP", tap!!.commandId)
        assertEquals("Sign In", tap.args["target"])

        val typeCmd = CommandParser.parse("Type hello world")
        assertNotNull(typeCmd)
        assertEquals("ACCESSIBILITY_TYPE", typeCmd!!.commandId)
        assertEquals("hello world", typeCmd.args["text"])

        val inspect = CommandParser.parse("Inspect screen")
        assertNotNull(inspect)
        assertEquals("ACCESSIBILITY_INSPECT", inspect!!.commandId)

        val sms = CommandParser.parse("Send sms to Priya saying I am late")
        assertNotNull(sms)
        assertEquals("SMS", sms!!.commandId)
        assertEquals("Priya", sms.args["recipient"])
        assertEquals("I am late", sms.args["message"])

        val wa = CommandParser.parse("Send whatsapp to Rahul saying Hey there")
        assertNotNull(wa)
        assertEquals("WHATSAPP_MSG", wa!!.commandId)
        assertEquals("Rahul", wa.args["contact"])
        assertEquals("Hey there", wa.args["message"])

        val ocr = CommandParser.parse("Extract screen text")
        assertNotNull(ocr)
        assertEquals("EXTRACT_SCREEN_TEXT", ocr!!.commandId)

        val workflow = CommandParser.parse("NOVA, open settings then scroll down")
        assertNotNull(workflow)
        assertEquals("ACCESSIBILITY_WORKFLOW", workflow!!.commandId)
        assertEquals(2, workflow.workflowSteps.size)
        assertEquals("OPEN_SETTINGS", workflow.workflowSteps[0].commandId)
        assertEquals("ACCESSIBILITY_SCROLL", workflow.workflowSteps[1].commandId)
    }
}
