package com.example.engine

import com.example.model.BedrockOutputFile
import com.example.model.ConversionOptions
import com.example.model.ConversionResult
import com.example.model.ConversionStats
import com.example.model.ExportPackageFormat
import com.example.model.JavaBlockStateDefinition
import com.example.model.JavaModArchive
import com.example.model.JavaRecipeDefinition
import com.example.model.JavaTextureAsset
import com.example.model.MappingSchema
import com.example.model.TextureCategory
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BedrockPackSynthesizer {

    fun convert(
        archive: JavaModArchive,
        schema: MappingSchema,
        options: ConversionOptions
    ): ConversionResult {
        val targetNs = JavaModParser.sanitizeIdentifier(
            options.targetNamespace.ifBlank { archive.modId }
        )
        val warnings = mutableListOf<String>()
        val outputFiles = mutableListOf<BedrockOutputFile>()

        if (archive.detectedClassCount > 0) {
            warnings.add(
                "Terdeteksi ${archive.detectedClassCount} file Java (.class). Logika eksekusi JVM tidak dikonversi otomatis; aset visual, block states, item IDs, dan resep data telah dipetakan."
            )
        }

        val engineVersionTuple = parseVersionTuple(schema.bedrockFormatVersion)
        val rpHeaderUuid = deterministicUuid("rp_header:$targetNs:${archive.version}")
        val rpModuleUuid = deterministicUuid("rp_module:$targetNs:${archive.version}")
        val bpHeaderUuid = deterministicUuid("bp_header:$targetNs:${archive.version}")
        val bpModuleUuid = deterministicUuid("bp_module:$targetNs:${archive.version}")

        // 1. Remap textures according to schema & target namespace
        val convertedTextures = archive.textures.map { tex ->
            val remappedTarget = when (tex.category) {
                TextureCategory.BLOCK -> "textures/blocks/${targetNs}_${tex.name}.png"
                TextureCategory.ITEM -> "textures/items/${targetNs}_${tex.name}.png"
                TextureCategory.ENTITY -> "textures/entity/$targetNs/${tex.name}.png"
                TextureCategory.GUI -> "textures/ui/$targetNs/${tex.name}.png"
                TextureCategory.PACK_ICON -> schema.packIconPath
            }
            tex.copy(
                id = "$targetNs:${tex.name}",
                namespace = targetNs,
                targetBedrockPath = remappedTarget
            )
        }

        // Check non-power-of-two textures
        convertedTextures.filter { it.category != TextureCategory.PACK_ICON }.forEach { tex ->
            if (tex.width != tex.height || (tex.width and (tex.width - 1)) != 0) {
                warnings.add("Tekstur ${tex.sourcePath} berukuran ${tex.width}x${tex.height} (disarankan kelipatan pangkat 2 seperti 16x16 atau 32x32 di Bedrock).")
            }
        }

        // 2. Resource Pack manifest.json
        val rpManifest = JSONObject().apply {
            put("format_version", 2)
            put("header", JSONObject().apply {
                put("name", "${archive.modName} [RP]")
                put("description", "Ported from Java (${archive.loaderType.displayName}) by ModPorter — ${archive.description}".take(160))
                put("uuid", rpHeaderUuid)
                put("version", JSONArray(listOf(1, 0, 0)))
                put("min_engine_version", JSONArray(engineVersionTuple))
            })
            put("modules", JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "resources")
                    put("uuid", rpModuleUuid)
                    put("version", JSONArray(listOf(1, 0, 0)))
                })
            })
        }.toString(2)
        outputFiles.addJson("RP", schema.manifestPath, rpManifest)

        // 3. pack_icon.png
        val existingIcon = convertedTextures.firstOrNull { it.category == TextureCategory.PACK_ICON }
        val iconBytes = existingIcon?.pngBytes
            ?: convertedTextures.firstOrNull()?.pngBytes
            ?: generateFallbackIconPng()
        outputFiles.addBinary("RP", schema.packIconPath, iconBytes)

        // 4. Copy converted textures to RP
        convertedTextures.filter { it.category != TextureCategory.PACK_ICON }.forEach { tex ->
            outputFiles.addBinary("RP", tex.targetBedrockPath, tex.pngBytes)
        }

        // 5. terrain_texture.json & item_texture.json
        val blockTextures = convertedTextures.filter { it.category == TextureCategory.BLOCK }
        val itemTextures = convertedTextures.filter { it.category == TextureCategory.ITEM }

        val terrainData = JSONObject()
        blockTextures.forEach { tex ->
            val texKey = "${targetNs}_${tex.name}"
            terrainData.put(texKey, JSONObject().apply {
                put("textures", tex.targetBedrockPath.removeSuffix(".png"))
            })
        }
        val terrainJson = JSONObject().apply {
            put("resource_pack_name", targetNs)
            put("texture_name", "atlas.terrain")
            put("padding", 8)
            put("num_mip_levels", 4)
            put("texture_data", terrainData)
        }.toString(2)
        outputFiles.addJson("RP", schema.terrainTextureAtlas, terrainJson)

        val itemData = JSONObject()
        itemTextures.forEach { tex ->
            val texKey = "${targetNs}_${tex.name}"
            itemData.put(texKey, JSONObject().apply {
                put("textures", tex.targetBedrockPath.removeSuffix(".png"))
            })
        }
        val itemAtlasJson = JSONObject().apply {
            put("resource_pack_name", targetNs)
            put("texture_name", "atlas.items")
            put("texture_data", itemData)
        }.toString(2)
        outputFiles.addJson("RP", schema.itemTextureAtlas, itemAtlasJson)

        // 6. blocks.json in RP
        val blocksRegistry = JSONObject().apply {
            put("format_version", JSONArray(listOf(1, 1, 0)))
        }
        val allBlockIds = (archive.blockStates.map { it.blockId } + archive.blockModels.map { it.blockId }).distinct()
        allBlockIds.forEach { blockId ->
            val matchingBlockModel = archive.blockModels.firstOrNull { it.blockId == blockId }
            val defaultTexName = matchingBlockModel?.texturesBySlot?.values?.firstOrNull()
                ?.substringAfterLast('/')
                ?.substringAfter(':')
                ?: blockId
            val texKey = if (blockTextures.any { it.name == defaultTexName }) {
                "${targetNs}_$defaultTexName"
            } else {
                blockTextures.firstOrNull { it.name.contains(blockId) }?.let { "${targetNs}_${it.name}" }
                    ?: "${targetNs}_$blockId"
            }
            blocksRegistry.put("$targetNs:$blockId", JSONObject().apply {
                put("textures", texKey)
                put("sound", "stone")
            })
        }
        outputFiles.addJson("RP", schema.blocksRegistry, blocksRegistry.toString(2))

        // 7. Language files (texts/languages.json & texts/en_US.lang)
        var translatedLangCount = 0
        if (options.convertLangFiles) {
            outputFiles.addJson("RP", schema.langIndex, JSONArray(listOf("en_US")).toString(2))
            val langLines = StringBuilder()
            langLines.appendLine("pack.name=${archive.modName}")
            langLines.appendLine("pack.description=${archive.description}")
            archive.langEntries.forEach { (javaKey, value) ->
                val bedrockKey = translateLangKey(javaKey, targetNs)
                langLines.appendLine("$bedrockKey=$value")
                translatedLangCount++
            }
            // Ensure fallback labels for blocks/items if lang wasn't explicit
            if (translatedLangCount == 0) {
                allBlockIds.forEach { id ->
                    langLines.appendLine("tile.$targetNs:$id.name=${prettyTitle(id)}")
                    translatedLangCount++
                }
                archive.itemModels.forEach { item ->
                    langLines.appendLine("item.$targetNs:${item.itemId}.name=${prettyTitle(item.itemId)}")
                    translatedLangCount++
                }
            }
            outputFiles.addJson("RP", "${schema.langDir}en_US.lang", langLines.toString())
        }

        // 8. Behavior Pack (for .mcaddon)
        var mappedBlockStatesCount = 0
        var mappedItemsCount = 0
        var portedRecipesCount = 0

        if (options.exportFormat == ExportPackageFormat.MCADDON) {
            val bpManifest = JSONObject().apply {
                put("format_version", 2)
                put("header", JSONObject().apply {
                    put("name", "${archive.modName} [BP]")
                    put("description", "Behavior Pack ported by ModPorter ($targetNs)")
                    put("uuid", bpHeaderUuid)
                    put("version", JSONArray(listOf(1, 0, 0)))
                    put("min_engine_version", JSONArray(engineVersionTuple))
                })
                put("modules", JSONArray().apply {
                    put(JSONObject().apply {
                        put("type", "data")
                        put("uuid", bpModuleUuid)
                        put("version", JSONArray(listOf(1, 0, 0)))
                    })
                })
                put("dependencies", JSONArray().apply {
                    put(JSONObject().apply {
                        put("uuid", rpHeaderUuid)
                        put("version", JSONArray(listOf(1, 0, 0)))
                    })
                })
            }.toString(2)
            outputFiles.addJson("BP", "manifest.json", bpManifest)

            // Translate BlockStates -> BP blocks/*.json
            val blockStatesToProcess = if (archive.blockStates.isNotEmpty()) {
                archive.blockStates
            } else {
                allBlockIds.map { id ->
                    JavaBlockStateDefinition(
                        namespace = targetNs,
                        blockId = id,
                        sourcePath = "inferred/$id.json",
                        rawJson = "{}",
                        variantKeys = listOf(""),
                        detectedProperties = emptyMap(),
                        referencedModels = emptyList()
                    )
                }
            }

            blockStatesToProcess.forEach { bs ->
                val blockJson = synthesizeBedrockBlock(bs, targetNs, schema)
                outputFiles.addJson("BP", "blocks/${bs.blockId}.json", blockJson)
                mappedBlockStatesCount++
            }

            // Translate Items -> BP items/*.json
            val itemCandidates = buildSet {
                archive.itemModels.forEach { add(it.itemId) }
                itemTextures.forEach { add(it.name) }
            }
            itemCandidates.forEach { itemId ->
                val model = archive.itemModels.firstOrNull { it.itemId == itemId }
                val itemJson = synthesizeBedrockItem(
                    itemId = itemId,
                    targetNs = targetNs,
                    parentModel = model?.parentModel,
                    schema = schema,
                    displayName = archive.langEntries["item.${archive.modId}.$itemId"]
                        ?: prettyTitle(itemId)
                )
                outputFiles.addJson("BP", "items/$itemId.json", itemJson)
                mappedItemsCount++
            }

            // Translate Recipes -> BP recipes/*.json
            if (options.includeRecipes) {
                archive.recipes.forEach { recipe ->
                    val converted = convertRecipe(recipe, targetNs, schema)
                    if (converted != null) {
                        outputFiles.addJson("BP", "recipes/${recipe.recipeId}.json", converted)
                        portedRecipesCount++
                    } else {
                        warnings.add("Tipe resep '${recipe.recipeType}' (${recipe.recipeId}) dilewati karena belum didukung di Bedrock statis.")
                    }
                }
            }
        } else {
            // Even in .mcpack (RP-only), count blockstate & item definitions mapped into RP blocks.json & item_texture.json
            mappedBlockStatesCount = archive.blockStates.size
            mappedItemsCount = archive.itemModels.size.coerceAtLeast(itemTextures.size)
        }

        val totalBytes = outputFiles.sumOf { it.byteCount.toLong() }
        val suggestedName = "${targetNs}_bedrock_${archive.version.replace(Regex("[^a-zA-Z0-9._-]"), "_")}.${options.exportFormat.extension}"

        return ConversionResult(
            modName = archive.modName,
            namespace = targetNs,
            exportFormat = options.exportFormat,
            suggestedFileName = suggestedName,
            outputFiles = outputFiles,
            convertedTextures = convertedTextures,
            warnings = warnings,
            stats = ConversionStats(
                texturesConverted = convertedTextures.count { it.category != TextureCategory.PACK_ICON },
                blockStatesMapped = mappedBlockStatesCount,
                itemsMapped = mappedItemsCount,
                recipesPorted = portedRecipesCount,
                langKeysTranslated = translatedLangCount,
                totalOutputFiles = outputFiles.size,
                totalOutputBytes = totalBytes
            ),
            generatedAtMillis = System.currentTimeMillis()
        )
    }

    fun packageToZipBytes(result: ConversionResult): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            result.outputFiles.forEach { file ->
                val zipPath = when (result.exportFormat) {
                    ExportPackageFormat.MCPACK -> file.relativePath
                    ExportPackageFormat.MCADDON -> when (file.packLayer) {
                        "RP" -> "resource_pack/${file.relativePath}"
                        "BP" -> "behavior_pack/${file.relativePath}"
                        else -> file.relativePath
                    }
                }
                val entry = ZipEntry(zipPath)
                zip.putNextEntry(entry)
                zip.write(file.bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun synthesizeBedrockBlock(
        bs: JavaBlockStateDefinition,
        targetNs: String,
        schema: MappingSchema
    ): String {
        val statesJson = JSONObject()
        val permutationsJson = JSONArray()

        bs.detectedProperties.forEach { (javaProp, values) ->
            val rule = schema.blockStateMappings.firstOrNull { it.javaProperty == javaProp }
            if (rule != null) {
                val stateKey = rule.bedrockStateKey.replace("{ns}", targetNs)
                val stateValues = JSONArray()
                val usedValues = if (values.isNotEmpty()) values.toList() else rule.bedrockValues
                usedValues.forEach { v ->
                    when (rule.bedrockStateType) {
                        "boolean" -> stateValues.put(v.toBooleanStrictOrNull() ?: false)
                        "int" -> stateValues.put(v.toIntOrNull() ?: 0)
                        else -> stateValues.put(v)
                    }
                }
                statesJson.put(stateKey, stateValues)

                usedValues.forEach { v ->
                    val condition = rule.molangTemplate
                        .replace("{ns}", targetNs)
                        .replace("{val}", v)
                    val compStr = rule.componentsByValue[v]
                    if (compStr != null) {
                        permutationsJson.put(JSONObject().apply {
                            put("condition", condition)
                            put("components", JSONObject(compStr))
                        })
                    }
                }
            }
        }

        val descriptionObj = JSONObject().apply {
            put("identifier", "$targetNs:${bs.blockId}")
            put("menu_category", JSONObject().apply {
                put("category", "construction")
            })
            if (statesJson.length() > 0) {
                put("states", statesJson)
            }
        }

        val componentsObj = JSONObject().apply {
            put("minecraft:destructible_by_mining", JSONObject().apply {
                put("seconds_to_destroy", 1.5)
            })
            put("minecraft:geometry", "minecraft:geometry.full_block")
            put("minecraft:material_instances", JSONObject().apply {
                put("*", JSONObject().apply {
                    put("texture", "${targetNs}_${bs.blockId}")
                    put("render_method", "opaque")
                })
            })
        }

        val blockRoot = JSONObject().apply {
            put("format_version", schema.bedrockFormatVersion)
            put("minecraft:block", JSONObject().apply {
                put("description", descriptionObj)
                put("components", componentsObj)
                if (permutationsJson.length() > 0) {
                    put("permutations", permutationsJson)
                }
            })
        }
        return blockRoot.toString(2)
    }

    private fun synthesizeBedrockItem(
        itemId: String,
        targetNs: String,
        parentModel: String?,
        schema: MappingSchema,
        displayName: String
    ): String {
        val javaId = "$targetNs:$itemId"
        val explicitRule = schema.itemIdMappings.firstOrNull { it.javaId == javaId }
        val bedrockIdentifier = explicitRule?.bedrockId ?: javaId
        val isHandEquipped = explicitRule?.handEquipped
            ?: (parentModel != null && schema.handEquippedParents.any { parentModel.contains(it.removePrefix("minecraft:")) })

        val root = JSONObject().apply {
            put("format_version", schema.bedrockFormatVersion)
            put("minecraft:item", JSONObject().apply {
                put("description", JSONObject().apply {
                    put("identifier", bedrockIdentifier)
                    put("menu_category", JSONObject().apply {
                        put("category", explicitRule?.category ?: "items")
                    })
                })
                put("components", JSONObject().apply {
                    put("minecraft:icon", "${targetNs}_$itemId")
                    put("minecraft:display_name", JSONObject().apply {
                        put("value", displayName)
                    })
                    put("minecraft:hand_equipped", isHandEquipped)
                    put("minecraft:max_stack_size", if (isHandEquipped) 1 else 64)
                })
            })
        }
        return root.toString(2)
    }

    private fun convertRecipe(
        recipe: JavaRecipeDefinition,
        targetNs: String,
        schema: MappingSchema
    ): String? = runCatching {
        val src = JSONObject(recipe.rawJson)
        val type = src.optString("type")
        val identifier = "$targetNs:${recipe.recipeId}"

        when {
            type.endsWith("crafting_shaped") -> {
                val pattern = src.optJSONArray("pattern") ?: return null
                val keyObj = src.optJSONObject("key") ?: return null
                val mappedKey = JSONObject()
                val keys = keyObj.keys()
                while (keys.hasNext()) {
                    val ch = keys.next()
                    val ingObj = keyObj.optJSONObject(ch)
                    val javaItem = ingObj?.optString("item").orEmpty().ifBlank {
                        ingObj?.optString("tag").orEmpty()
                    }
                    if (javaItem.isNotBlank()) {
                        mappedKey.put(ch, JSONObject().apply {
                            put("item", mapItemId(javaItem, recipe.namespace, targetNs, schema))
                        })
                    }
                }
                val resultObj = src.optJSONObject("result") ?: return null
                val resultItem = resultObj.optString("id").ifBlank { resultObj.optString("item") }
                val count = resultObj.optInt("count", 1)

                JSONObject().apply {
                    put("format_version", schema.bedrockFormatVersion)
                    put("minecraft:recipe_shaped", JSONObject().apply {
                        put("description", JSONObject().apply { put("identifier", identifier) })
                        put("tags", JSONArray(listOf("crafting_table")))
                        put("pattern", pattern)
                        put("key", mappedKey)
                        put("result", JSONObject().apply {
                            put("item", mapItemId(resultItem, recipe.namespace, targetNs, schema))
                            put("count", count)
                        })
                    })
                }.toString(2)
            }
            type.endsWith("crafting_shapeless") -> {
                val ingredients = src.optJSONArray("ingredients") ?: return null
                val mappedIngredients = JSONArray()
                for (i in 0 until ingredients.length()) {
                    val ing = ingredients.optJSONObject(i) ?: continue
                    val javaItem = ing.optString("item").ifBlank { ing.optString("tag") }
                    if (javaItem.isNotBlank()) {
                        mappedIngredients.put(JSONObject().apply {
                            put("item", mapItemId(javaItem, recipe.namespace, targetNs, schema))
                        })
                    }
                }
                val resultObj = src.optJSONObject("result") ?: return null
                val resultItem = resultObj.optString("id").ifBlank { resultObj.optString("item") }
                val count = resultObj.optInt("count", 1)

                JSONObject().apply {
                    put("format_version", schema.bedrockFormatVersion)
                    put("minecraft:recipe_shapeless", JSONObject().apply {
                        put("description", JSONObject().apply { put("identifier", identifier) })
                        put("tags", JSONArray(listOf("crafting_table")))
                        put("ingredients", mappedIngredients)
                        put("result", JSONObject().apply {
                            put("item", mapItemId(resultItem, recipe.namespace, targetNs, schema))
                            put("count", count)
                        })
                    })
                }.toString(2)
            }
            type.endsWith("smelting") || type.endsWith("blasting") -> {
                val ing = src.optJSONObject("ingredient") ?: return null
                val inputItem = ing.optString("item")
                val resultRaw = src.opt("result")
                val outputItem = when (resultRaw) {
                    is String -> resultRaw
                    is JSONObject -> resultRaw.optString("id").ifBlank { resultRaw.optString("item") }
                    else -> ""
                }
                if (inputItem.isBlank() || outputItem.isBlank()) return null

                JSONObject().apply {
                    put("format_version", schema.bedrockFormatVersion)
                    put("minecraft:recipe_furnace", JSONObject().apply {
                        put("description", JSONObject().apply { put("identifier", identifier) })
                        put("tags", JSONArray(listOf(if (type.endsWith("blasting")) "blast_furnace" else "furnace")))
                        put("input", mapItemId(inputItem, recipe.namespace, targetNs, schema))
                        put("output", mapItemId(outputItem, recipe.namespace, targetNs, schema))
                    })
                }.toString(2)
            }
            else -> null
        }
    }.getOrNull()

    private fun mapItemId(
        rawId: String,
        sourceModNs: String,
        targetNs: String,
        schema: MappingSchema
    ): String {
        val explicit = schema.itemIdMappings.firstOrNull { it.javaId == rawId }
        if (explicit != null) return explicit.bedrockId
        if (rawId.startsWith("$sourceModNs:")) {
            return "$targetNs:${rawId.substringAfter(':')}"
        }
        return rawId
    }

    private fun translateLangKey(javaKey: String, targetNs: String): String {
        val parts = javaKey.split(".")
        return when {
            parts.size >= 3 && parts[0] == "block" -> "tile.$targetNs:${parts.drop(2).joinToString(".")}.name"
            parts.size >= 3 && parts[0] == "item" -> "item.$targetNs:${parts.drop(2).joinToString(".")}.name"
            parts.size >= 3 && parts[0] == "entity" -> "entity.$targetNs:${parts.drop(2).joinToString(".")}.name"
            else -> javaKey
        }
    }

    private fun prettyTitle(raw: String): String {
        return raw.split('_').joinToString(" ") { word ->
            word.replaceFirstChar { it.uppercase() }
        }
    }

    private fun parseVersionTuple(versionStr: String): List<Int> {
        val parts = versionStr.split('.').mapNotNull { it.toIntOrNull() }
        return if (parts.size >= 3) parts.take(3) else listOf(1, 21, 40)
    }

    private fun deterministicUuid(seed: String): String {
        return UUID.nameUUIDFromBytes(seed.toByteArray(Charsets.UTF_8)).toString()
    }

    private fun MutableList<BedrockOutputFile>.addJson(layer: String, path: String, content: String) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        add(
            BedrockOutputFile(
                relativePath = path,
                packLayer = layer,
                byteCount = bytes.size,
                textPreview = content,
                bytes = bytes
            )
        )
    }

    private fun MutableList<BedrockOutputFile>.addBinary(layer: String, path: String, bytes: ByteArray) {
        add(
            BedrockOutputFile(
                relativePath = path,
                packLayer = layer,
                byteCount = bytes.size,
                textPreview = null,
                bytes = bytes
            )
        )
    }

    private fun generateFallbackIconPng(): ByteArray {
        return PngPixelBuilder.createSolidVoxelPng(
            width = 32,
            height = 32,
            primaryRgb = 0x3DDC84,
            accentRgb = 0xFFB74D,
            bgRgb = 0x0F1720
        )
    }
}

object PngPixelBuilder {
    fun createSolidVoxelPng(
        width: Int,
        height: Int,
        primaryRgb: Int,
        accentRgb: Int,
        bgRgb: Int
    ): ByteArray {
        val rawScanlines = ByteArray(height * (1 + width * 4))
        for (y in 0 until height) {
            val rowStart = y * (1 + width * 4)
            rawScanlines[rowStart] = 0 // Filter type None
            for (x in 0 until width) {
                val px = rowStart + 1 + x * 4
                val isBorder = x == 0 || y == 0 || x == width - 1 || y == height - 1
                val isInnerHighlight = (x in (width / 4)..(3 * width / 4)) && (y in (height / 4)..(3 * height / 4))
                val isChecker = ((x + y) % 2 == 0)
                val rgb = when {
                    isBorder -> bgRgb
                    isInnerHighlight && isChecker -> accentRgb
                    isInnerHighlight -> primaryRgb
                    isChecker -> primaryRgb
                    else -> blend(primaryRgb, bgRgb, 0.4f)
                }
                rawScanlines[px] = ((rgb shr 16) and 0xFF).toByte()
                rawScanlines[px + 1] = ((rgb shr 8) and 0xFF).toByte()
                rawScanlines[px + 2] = (rgb and 0xFF).toByte()
                rawScanlines[px + 3] = 0xFF.toByte()
            }
        }
        return encodeRgbaPng(width, height, rawScanlines)
    }

    fun createPickaxePng(): ByteArray {
        val size = 16
        val raw = ByteArray(size * (1 + size * 4))
        val pixels = arrayOf(
            "................",
            ".......GGGGGG...",
            "......GLLLLLLG..",
            "...........GLLG.",
            "..........GLLG..",
            ".........GLLG...",
            "........GWLG....",
            ".......GWGG.....",
            "......GWG.......",
            ".....GWG........",
            "....GWG.........",
            "...GWG..........",
            "..GWG...........",
            ".GWG............",
            ".GG.............",
            "................"
        )
        for (y in 0 until size) {
            val rowStart = y * (1 + size * 4)
            raw[rowStart] = 0
            val line = pixels[y]
            for (x in 0 until size) {
                val px = rowStart + 1 + x * 4
                val ch = line[x]
                val rgba = when (ch) {
                    'G' -> 0x0B3D24FF.toInt()
                    'L' -> 0x3DDC84FF.toInt()
                    'W' -> 0xFFB74DFF.toInt()
                    else -> 0x00000000
                }
                raw[px] = ((rgba ushr 24) and 0xFF).toByte()
                raw[px + 1] = ((rgba ushr 16) and 0xFF).toByte()
                raw[px + 2] = ((rgba ushr 8) and 0xFF).toByte()
                raw[px + 3] = (rgba and 0xFF).toByte()
            }
        }
        return encodeRgbaPng(size, size, raw)
    }

    private fun blend(a: Int, b: Int, ratio: Float): Int {
        val r = (((a shr 16) and 0xFF) * (1 - ratio) + ((b shr 16) and 0xFF) * ratio).toInt()
        val g = (((a shr 8) and 0xFF) * (1 - ratio) + ((b shr 8) and 0xFF) * ratio).toInt()
        val bl = ((a and 0xFF) * (1 - ratio) + (b and 0xFF) * ratio).toInt()
        return (r shl 16) or (g shl 8) or bl
    }

    private fun encodeRgbaPng(width: Int, height: Int, rawScanlines: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        // PNG Signature
        baos.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        // IHDR
        val ihdr = ByteBuffer.allocate(13)
            .putInt(width)
            .putInt(height)
            .put(8.toByte()) // bit depth
            .put(6.toByte()) // color type RGBA
            .put(0.toByte()) // compression
            .put(0.toByte()) // filter
            .put(0.toByte()) // interlace
            .array()
        writeChunk(baos, "IHDR", ihdr)

        // IDAT
        val deflater = Deflater()
        deflater.setInput(rawScanlines)
        deflater.finish()
        val compressed = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(buf)
            compressed.write(buf, 0, count)
        }
        deflater.end()
        writeChunk(baos, "IDAT", compressed.toByteArray())

        // IEND
        writeChunk(baos, "IEND", ByteArray(0))
        return baos.toByteArray()
    }

    private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val lenBytes = ByteBuffer.allocate(4).putInt(data.size).array()
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        out.write(lenBytes)
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        out.write(ByteBuffer.allocate(4).putInt(crc.value.toInt()).array())
    }
}
