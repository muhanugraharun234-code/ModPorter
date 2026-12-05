package com.example.engine

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates a genuine in-memory Fabric .jar archive ONLY when the user explicitly
 * taps "Muat Contoh Mod .jar" to test the full ZIP-to-Bedrock pipeline.
 */
object SampleModGenerator {

    fun buildSampleFabricModJar(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.addText(
                "fabric.mod.json",
                """
                {
                  "schemaVersion": 1,
                  "id": "emerald_forge",
                  "version": "1.4.2",
                  "name": "Emerald Forge Mod",
                  "description": "Menambahkan Emerald Foundry Block dengan state arah & menyala, Emerald Ore, dan Emerald Pickaxe.",
                  "authors": ["ModPorter Fixture"]
                }
                """.trimIndent()
            )
            zip.addText(
                "assets/emerald_forge/blockstates/emerald_foundry.json",
                """
                {
                  "variants": {
                    "facing=north,lit=false": { "model": "emerald_forge:block/emerald_foundry" },
                    "facing=south,lit=false": { "model": "emerald_forge:block/emerald_foundry", "y": 180 },
                    "facing=east,lit=false": { "model": "emerald_forge:block/emerald_foundry", "y": 90 },
                    "facing=west,lit=false": { "model": "emerald_forge:block/emerald_foundry", "y": 270 },
                    "facing=north,lit=true": { "model": "emerald_forge:block/emerald_foundry_on" },
                    "facing=south,lit=true": { "model": "emerald_forge:block/emerald_foundry_on", "y": 180 },
                    "facing=east,lit=true": { "model": "emerald_forge:block/emerald_foundry_on", "y": 90 },
                    "facing=west,lit=true": { "model": "emerald_forge:block/emerald_foundry_on", "y": 270 }
                  }
                }
                """.trimIndent()
            )
            zip.addText(
                "assets/emerald_forge/blockstates/ember_crystal_block.json",
                """
                {
                  "variants": {
                    "powered=false": { "model": "emerald_forge:block/ember_crystal_block" },
                    "powered=true": { "model": "emerald_forge:block/ember_crystal_block" }
                  }
                }
                """.trimIndent()
            )
            zip.addText(
                "assets/emerald_forge/models/block/emerald_foundry.json",
                """
                {
                  "parent": "minecraft:block/orientable",
                  "textures": {
                    "front": "emerald_forge:block/emerald_foundry",
                    "side": "emerald_forge:block/ember_crystal_block"
                  }
                }
                """.trimIndent()
            )
            zip.addText(
                "assets/emerald_forge/models/item/emerald_pickaxe.json",
                """
                {
                  "parent": "minecraft:item/handheld",
                  "textures": {
                    "layer0": "emerald_forge:item/emerald_pickaxe"
                  }
                }
                """.trimIndent()
            )
            zip.addText(
                "assets/emerald_forge/models/item/charged_emerald.json",
                """
                {
                  "parent": "minecraft:item/generated",
                  "textures": {
                    "layer0": "emerald_forge:item/charged_emerald"
                  }
                }
                """.trimIndent()
            )
            zip.addText(
                "assets/emerald_forge/lang/en_us.json",
                """
                {
                  "block.emerald_forge.emerald_foundry": "Emerald Foundry",
                  "block.emerald_forge.ember_crystal_block": "Ember Crystal Block",
                  "item.emerald_forge.emerald_pickaxe": "Emerald Pickaxe",
                  "item.emerald_forge.charged_emerald": "Charged Emerald"
                }
                """.trimIndent()
            )
            zip.addText(
                "data/emerald_forge/recipes/emerald_pickaxe.json",
                """
                {
                  "type": "minecraft:crafting_shaped",
                  "pattern": [
                    "EEE",
                    " S ",
                    " S "
                  ],
                  "key": {
                    "E": { "item": "emerald_forge:charged_emerald" },
                    "S": { "item": "minecraft:stick" }
                  },
                  "result": {
                    "id": "emerald_forge:emerald_pickaxe",
                    "count": 1
                  }
                }
                """.trimIndent()
            )
            zip.addBytes(
                "assets/emerald_forge/textures/block/emerald_foundry.png",
                PngPixelBuilder.createSolidVoxelPng(16, 16, 0x26A668, 0xFFB74D, 0x102820)
            )
            zip.addBytes(
                "assets/emerald_forge/textures/block/ember_crystal_block.png",
                PngPixelBuilder.createSolidVoxelPng(16, 16, 0xE67E22, 0x4FC3F7, 0x2B1608)
            )
            zip.addBytes(
                "assets/emerald_forge/textures/item/emerald_pickaxe.png",
                PngPixelBuilder.createPickaxePng()
            )
            zip.addBytes(
                "assets/emerald_forge/textures/item/charged_emerald.png",
                PngPixelBuilder.createSolidVoxelPng(16, 16, 0x3DDC84, 0xB3E5FC, 0x052814)
            )
            zip.addBytes(
                "pack.png",
                PngPixelBuilder.createSolidVoxelPng(32, 32, 0x3DDC84, 0xFFB74D, 0x0F1720)
            )
        }
        return out.toByteArray()
    }

    private fun ZipOutputStream.addText(path: String, text: String) {
        addBytes(path, text.toByteArray(Charsets.UTF_8))
    }

    private fun ZipOutputStream.addBytes(path: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(path))
        write(bytes)
        closeEntry()
    }
}
