package com.example

import com.example.engine.JavaModParser
import com.example.engine.PngPixelBuilder
import com.example.engine.SampleModGenerator
import com.example.model.KeybindActionCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class ExampleUnitTest {

    @Test
    fun sanitizeIdentifier_normalizesModId() {
        assertEquals("emerald_forge_mod", JavaModParser.sanitizeIdentifier("Emerald-Forge Mod!"))
        assertEquals("custom_mod", JavaModParser.sanitizeIdentifier("   "))
    }

    @Test
    fun pngBuilder_writesValidIhdrDimensions() {
        val png = PngPixelBuilder.createSolidVoxelPng(16, 16, 0x3DDC84, 0xFFB74D, 0x0F1720)
        val (w, h) = JavaModParser.readPngDimensions(png)
        assertEquals(16, w)
        assertEquals(16, h)

        val pickaxe = PngPixelBuilder.createPickaxePng()
        val (pw, ph) = JavaModParser.readPngDimensions(pickaxe)
        assertEquals(16, pw)
        assertEquals(16, ph)

        listOf('M', 'V', 'J', 'B', 'K', 'R', 'G', 'X', 'Z').forEach { key ->
            val keycap = PngPixelBuilder.createKeycapButtonPng(key, 0x3DDC84)
            val (kw, kh) = JavaModParser.readPngDimensions(keycap)
            assertEquals(16, kw)
            assertEquals(16, kh)
        }
    }

    @Test
    fun classKeybindSignal_extractsOnlyRealGlfwAndLangKeys() {
        val fakeClassBytes = ("\u0000\u0001KeyMapping\u0000GLFW_KEY_V\u0000key.voicechat.gui\u0000").toByteArray(Charsets.UTF_8)
        val signals = JavaModParser.extractClassKeySignals("de/maxhenkel/voicechat/KeyEvents.class", fakeClassBytes)
        assertEquals(1, signals.size)
        assertEquals("V", signals[0].keyLetter)
        assertEquals("key.voicechat.gui", signals[0].translationKeyHint)
    }

    @Test
    fun resolveKeybinds_prioritizesOnlyEssentialMenuKeys() {
        val lang = linkedMapOf(
            "key.categories.voicechat" to "Voice Chat",
            "key.voicechat.gui" to "Voice Chat GUI",
            "key.voicechat.mute_microphone" to "Mute Microphone",
            "key.voicechat.hide_icons" to "Hide Icons",
            "key.voicechat.whisper" to "Whisper"
        )
        val signals = listOf(
            JavaModParser.ClassKeySignal("voicechat/KeyEvents.class", "V", "key.voicechat.gui"),
            JavaModParser.ClassKeySignal("voicechat/KeyEvents.class", "M", "key.voicechat.mute_microphone"),
            JavaModParser.ClassKeySignal("voicechat/KeyEvents.class", "H", "key.voicechat.hide_icons")
        )
        val resolved = JavaModParser.resolveKeybinds("voicechat", "Simple Voice Chat", lang, signals)

        // Category header ignored, essential picks only the primary [V] Voice Chat GUI
        assertFalse(resolved.any { it.translationKey.startsWith("key.categories.") })
        val essentials = resolved.filter { it.isEssential }
        assertEquals(1, essentials.size)
        assertEquals("V", essentials[0].suggestedKey)
        assertEquals(KeybindActionCategory.VOICE_CHAT, essentials[0].actionCategory)
        assertFalse(resolved.any { it.suggestedKey == "R" || it.suggestedKey == "G" })
    }

    @Test
    fun sampleModGenerator_containsExpectedFabricStructure() {
        val jarBytes = SampleModGenerator.buildSampleFabricModJar()
        val entries = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(jarBytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries.add(entry.name)
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        assertTrue(entries.contains("fabric.mod.json"))
        assertTrue(entries.contains("assets/emerald_forge/blockstates/emerald_foundry.json"))
        assertTrue(entries.contains("assets/emerald_forge/textures/block/emerald_foundry.png"))
        assertTrue(entries.contains("assets/emerald_forge/textures/item/emerald_pickaxe.png"))
        assertTrue(entries.contains("assets/emerald_forge/lang/en_us.json"))
        assertTrue(entries.contains("data/emerald_forge/recipes/emerald_pickaxe.json"))
    }
}
