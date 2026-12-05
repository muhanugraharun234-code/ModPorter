package com.example

import com.example.engine.JavaModParser
import com.example.engine.PngPixelBuilder
import com.example.engine.SampleModGenerator
import org.junit.Assert.assertEquals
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
