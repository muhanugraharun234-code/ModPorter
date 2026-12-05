package com.example.engine

import com.example.model.BedrockActionButtonSpec
import com.example.model.BedrockOutputFile
import com.example.model.ConversionOptions
import com.example.model.ConversionResult
import com.example.model.ConversionStats
import com.example.model.ExportBundleTarget
import com.example.model.ExportPackageFormat
import com.example.model.JavaBlockStateDefinition
import com.example.model.JavaKeybindDefinition
import com.example.model.JavaModArchive
import com.example.model.JavaRecipeDefinition
import com.example.model.JavaTextureAsset
import com.example.model.KeybindActionCategory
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
        val bpScriptUuid = deterministicUuid("bp_script:$targetNs:${archive.version}")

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
        }.toMutableList()

        // Check non-power-of-two textures
        convertedTextures.filter { it.category != TextureCategory.PACK_ICON }.forEach { tex ->
            if (tex.width != tex.height || (tex.width and (tex.width - 1)) != 0) {
                warnings.add("Tekstur ${tex.sourcePath} berukuran ${tex.width}x${tex.height} (disarankan kelipatan pangkat 2 seperti 16x16 atau 32x32 di Bedrock).")
            }
        }

        // 1b. Synthesize ONLY essential/selected Bedrock Action Buttons genuinely needed by this mod
        val hasModContent = archive.blockStates.isNotEmpty() ||
            archive.blockModels.isNotEmpty() ||
            archive.itemModels.isNotEmpty() ||
            convertedTextures.any { it.category == TextureCategory.BLOCK || it.category == TextureCategory.ITEM }

        val activeKeybinds = resolveActiveKeybinds(
            archive = archive,
            options = options,
            hasModContent = hasModContent
        )

        val actionButtons = activeKeybinds.map { keyDef ->
            val shortId = JavaModParser.sanitizeIdentifier(keyDef.id)
            BedrockActionButtonSpec(
                id = keyDef.id,
                javaKeyLabel = keyDef.suggestedKey,
                bedrockItemId = "$targetNs:$shortId",
                title = "Tombol [${keyDef.suggestedKey}] • ${keyDef.label}",
                description = buildKeybindDescription(keyDef, archive.modName),
                scriptEventId = "$targetNs:$shortId",
                actionCategory = keyDef.actionCategory,
                isEssential = keyDef.isEssential
            )
        }

        actionButtons.forEach { btn ->
            val shortId = btn.bedrockItemId.substringAfter(':')
            val letter = btn.javaKeyLabel.firstOrNull { it.isLetterOrDigit() } ?: 'M'
            val rgb = when (btn.actionCategory) {
                KeybindActionCategory.VOICE_CHAT -> 0x00E5FF
                KeybindActionCategory.MAP_WAYPOINT -> 0x3DDC84
                KeybindActionCategory.MENU_GUI -> 0x5CE6A0
                KeybindActionCategory.ACTION_TRIGGER -> 0xFFB74D
                KeybindActionCategory.UTILITY_TOGGLE -> 0xB388FF
            }
            val png = PngPixelBuilder.createKeycapButtonPng(letter, rgb)
            convertedTextures.add(
                JavaTextureAsset(
                    id = "$targetNs:$shortId",
                    namespace = targetNs,
                    name = shortId,
                    category = TextureCategory.ITEM,
                    sourcePath = "generated/keybinds/$shortId.png",
                    targetBedrockPath = "textures/items/${targetNs}_$shortId.png",
                    width = 16,
                    height = 16,
                    pngBytes = png
                )
            )
        }

        // 2. Resource Pack manifest.json
        val rpManifest = JSONObject().apply {
            put("format_version", 2)
            put("header", JSONObject().apply {
                put("name", "${archive.modName} [RP]")
                put("description", "Resource Pack hasil porting ModPorter (${archive.loaderType.displayName}) — ${archive.description}".take(160))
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

        // 3. pack_icon.png (added to BOTH RP and BP so Bedrock shows icon on both packs)
        val existingIcon = convertedTextures.firstOrNull { it.category == TextureCategory.PACK_ICON }
        val iconBytes = existingIcon?.pngBytes
            ?: convertedTextures.firstOrNull()?.pngBytes
            ?: generateFallbackIconPng()
        outputFiles.addBinary("RP", schema.packIconPath, iconBytes)
        outputFiles.addBinary("BP", "pack_icon.png", iconBytes)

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

        // 7. Language files (texts/languages.json, en_US.lang & id_ID.lang)
        var translatedLangCount = 0
        if (options.convertLangFiles) {
            outputFiles.addJson("RP", schema.langIndex, JSONArray(listOf("en_US", "id_ID")).toString(2))
            val langLines = StringBuilder()
            langLines.appendLine("pack.name=${archive.modName}")
            langLines.appendLine("pack.description=${archive.description}")
            archive.langEntries.forEach { (javaKey, value) ->
                val bedrockKey = translateLangKey(javaKey, targetNs)
                langLines.appendLine("$bedrockKey=$value")
                translatedLangCount++
            }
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
            actionButtons.forEach { btn ->
                langLines.appendLine("item.${btn.bedrockItemId}.name=${btn.title}")
                translatedLangCount++
            }
            val langText = langLines.toString()
            outputFiles.addJson("RP", "${schema.langDir}en_US.lang", langText)
            outputFiles.addJson("RP", "${schema.langDir}id_ID.lang", langText)
        }

        // 8. Behavior Pack (ALWAYS synthesized so BP + RP both work in Minecraft Bedrock!)
        var mappedBlockStatesCount = 0
        var mappedItemsCount = 0
        var portedRecipesCount = 0
        val hasActionButtons = actionButtons.isNotEmpty()

        val bpDependencies = JSONArray().apply {
            put(JSONObject().apply {
                put("uuid", rpHeaderUuid)
                put("version", JSONArray(listOf(1, 0, 0)))
            })
            if (hasActionButtons) {
                put(JSONObject().apply {
                    put("module_name", "@minecraft/server")
                    put("version", "1.14.0")
                })
                put(JSONObject().apply {
                    put("module_name", "@minecraft/server-ui")
                    put("version", "1.3.0")
                })
            }
        }
        val bpModules = JSONArray().apply {
            put(JSONObject().apply {
                put("type", "data")
                put("uuid", bpModuleUuid)
                put("version", JSONArray(listOf(1, 0, 0)))
            })
            if (hasActionButtons) {
                put(JSONObject().apply {
                    put("type", "script")
                    put("language", "javascript")
                    put("entry", "scripts/main.js")
                    put("uuid", bpScriptUuid)
                    put("version", JSONArray(listOf(1, 0, 0)))
                })
            }
        }
        val bpManifest = JSONObject().apply {
            put("format_version", 2)
            put("header", JSONObject().apply {
                put("name", "${archive.modName} [BP]")
                put("description", if (hasActionButtons) "Behavior Pack hasil porting ModPorter ($targetNs) + Tombol Kontrol" else "Behavior Pack hasil porting ModPorter ($targetNs)")
                put("uuid", bpHeaderUuid)
                put("version", JSONArray(listOf(1, 0, 0)))
                put("min_engine_version", JSONArray(engineVersionTuple))
            })
            put("modules", bpModules)
            put("dependencies", bpDependencies)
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
        val generatedButtonIds = actionButtons.map { it.bedrockItemId.substringAfter(':') }.toSet()
        val itemCandidates = buildSet {
            archive.itemModels.forEach { add(it.itemId) }
            itemTextures.filter { it.name !in generatedButtonIds }.forEach { add(it.name) }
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

        // Synthesize Bedrock Hotbar Keybind Trigger Items + Script API controller ONLY for active buttons
        if (hasActionButtons) {
            actionButtons.forEach { btn ->
                val shortId = btn.bedrockItemId.substringAfter(':')
                val itemJson = synthesizeKeybindButtonItem(
                    itemId = shortId,
                    targetNs = targetNs,
                    schema = schema,
                    displayName = btn.title
                )
                outputFiles.addJson("BP", "items/$shortId.json", itemJson)
            }
            val scriptJs = synthesizeActionButtonScript(
                modName = archive.modName,
                targetNs = targetNs,
                blockIds = blockStatesToProcess.map { it.blockId },
                itemIds = itemCandidates.toList(),
                actionButtons = actionButtons
            )
            outputFiles.addJson("BP", "scripts/main.js", scriptJs)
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

        // 9. Build Usage Guide (in-app & bundled README_CARA_PAKAI.txt)
        val firstItemId = itemCandidates.firstOrNull()?.let { "$targetNs:$it" }
            ?: allBlockIds.firstOrNull()?.let { "$targetNs:$it" }
            ?: actionButtons.firstOrNull()?.bedrockItemId
            ?: "$targetNs:${archive.modId}"
        val usageSteps = buildUsageGuideSteps(
            modName = archive.modName,
            targetNs = targetNs,
            sampleItemId = firstItemId,
            actionButtons = actionButtons
        )
        val readmeContent = buildString {
            appendLine("=== PANDUAN PEMAKAIAN ADDON ${archive.modName.uppercase()} (MODPORTER) ===")
            appendLine()
            usageSteps.forEachIndexed { index, step ->
                appendLine("${index + 1}. $step")
            }
            if (actionButtons.isNotEmpty()) {
                appendLine()
                appendLine("=== TOMBOL AKSI PENGGANTI KEYBIND JAVA ===")
                actionButtons.forEach { btn ->
                    appendLine("- [${btn.javaKeyLabel}] ${btn.title} -> Item: ${btn.bedrockItemId} | Command: /scriptevent ${btn.scriptEventId}")
                }
            }
        }
        outputFiles.addJson("ROOT", "README_CARA_PAKAI.txt", readmeContent)

        val rpCount = outputFiles.count { it.packLayer == "RP" }
        val bpCount = outputFiles.count { it.packLayer == "BP" }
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
                totalOutputBytes = totalBytes,
                rpFileCount = rpCount,
                bpFileCount = bpCount,
                actionButtonCount = actionButtons.size
            ),
            generatedAtMillis = System.currentTimeMillis(),
            actionButtons = actionButtons,
            usageGuideSteps = usageSteps
        )
    }

    fun packageToZipBytes(
        result: ConversionResult,
        bundleTarget: ExportBundleTarget = when (result.exportFormat) {
            ExportPackageFormat.MCADDON -> ExportBundleTarget.UNIFIED_MCADDON
            ExportPackageFormat.MCPACK -> ExportBundleTarget.RP_MCPACK
        }
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            result.outputFiles.forEach { file ->
                val zipPath: String? = when (bundleTarget) {
                    ExportBundleTarget.UNIFIED_MCADDON -> when (file.packLayer) {
                        "RP" -> "resource_pack/${file.relativePath}"
                        "BP" -> "behavior_pack/${file.relativePath}"
                        else -> file.relativePath
                    }
                    ExportBundleTarget.RP_MCPACK -> if (file.packLayer == "RP") file.relativePath else null
                    ExportBundleTarget.BP_MCPACK -> if (file.packLayer == "BP") file.relativePath else null
                }
                if (zipPath != null) {
                    val entry = ZipEntry(zipPath)
                    zip.putNextEntry(entry)
                    zip.write(file.bytes)
                    zip.closeEntry()
                }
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
                    put("minecraft:icon", JSONObject().apply {
                        put("textures", JSONObject().apply {
                            put("default", "${targetNs}_$itemId")
                        })
                    })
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

    private fun synthesizeKeybindButtonItem(
        itemId: String,
        targetNs: String,
        schema: MappingSchema,
        displayName: String
    ): String {
        val root = JSONObject().apply {
            put("format_version", schema.bedrockFormatVersion)
            put("minecraft:item", JSONObject().apply {
                put("description", JSONObject().apply {
                    put("identifier", "$targetNs:$itemId")
                    put("menu_category", JSONObject().apply {
                        put("category", "equipment")
                    })
                })
                put("components", JSONObject().apply {
                    put("minecraft:icon", JSONObject().apply {
                        put("textures", JSONObject().apply {
                            put("default", "${targetNs}_$itemId")
                        })
                    })
                    put("minecraft:display_name", JSONObject().apply {
                        put("value", displayName)
                    })
                    put("minecraft:hand_equipped", true)
                    put("minecraft:max_stack_size", 1)
                })
            })
        }
        return root.toString(2)
    }

    private fun resolveActiveKeybinds(
        archive: JavaModArchive,
        options: ConversionOptions,
        hasModContent: Boolean
    ): List<JavaKeybindDefinition> {
        if (!options.includeKeybindButtons) return emptyList()

        val allCandidates = (archive.detectedKeybinds + options.customKeybinds).distinctBy { it.id }

        if (options.selectedKeybindIds != null) {
            return allCandidates.filter { it.id in options.selectedKeybindIds }
        }

        val essentials = allCandidates.filter { it.isEssential }.take(2)
        if (essentials.isNotEmpty()) return essentials
        if (allCandidates.isNotEmpty()) return allCandidates.take(1)

        if (hasModContent) {
            return listOf(
                JavaKeybindDefinition(
                    id = "menu_mod",
                    translationKey = "key.${archive.modId}.menu",
                    label = "Menu ${archive.modName}",
                    suggestedKey = "M",
                    actionCategory = KeybindActionCategory.MENU_GUI,
                    isEssential = true,
                    sourceHint = "Aset Mod"
                )
            )
        }

        return emptyList()
    }

    private fun buildKeybindDescription(keyDef: JavaKeybindDefinition, modName: String): String {
        return when (keyDef.actionCategory) {
            KeybindActionCategory.VOICE_CHAT ->
                "Tekan item ini di hotbar untuk membuka menu Voice Chat (Mute Mic, Mode Proximity, & Pemain Sekitar)."
            KeybindActionCategory.MAP_WAYPOINT ->
                "Tekan item ini di hotbar untuk membuka menu Peta, koordinat real-time, & simpan/teleport Waypoint."
            KeybindActionCategory.MENU_GUI ->
                "Tekan item ini di hotbar untuk membuka menu interaktif & daftar item/blok $modName."
            KeybindActionCategory.UTILITY_TOGGLE ->
                "Tekan item ini di hotbar untuk toggle status '${keyDef.label}' di $modName."
            KeybindActionCategory.ACTION_TRIGGER ->
                "Tekan item ini di hotbar untuk menjalankan '${keyDef.label}' (${keyDef.suggestedKey}) di $modName."
        }
    }

    private fun synthesizeActionButtonScript(
        modName: String,
        targetNs: String,
        blockIds: List<String>,
        itemIds: List<String>,
        actionButtons: List<BedrockActionButtonSpec>
    ): String {
        val safeModName = modName.replace("\"", "").replace("\\", "")
        val allModAssets = (itemIds.map { "$targetNs:$it" } + blockIds.map { "$targetNs:$it" }).distinct().take(16)
        val assetsArrayLiteral = allModAssets.joinToString(", ") { "\"$it\"" }
        val buttonsJsonLiteral = actionButtons.joinToString(",\n  ") { btn ->
            val safeTitle = btn.title.replace("\"", "").replace("\\", "")
            val safeKey = btn.javaKeyLabel.replace("\"", "")
            """{ id: "${btn.bedrockItemId}", eventId: "${btn.scriptEventId}", key: "$safeKey", title: "$safeTitle", category: "${btn.actionCategory.name}" }"""
        }

        return """
            import { world, system } from "@minecraft/server";
            import { ActionFormData } from "@minecraft/server-ui";

            const MOD_NS = "$targetNs";
            const MOD_NAME = "$safeModName";
            const MOD_ASSETS = [$assetsArrayLiteral];
            const ACTIVE_BUTTONS = [
              $buttonsJsonLiteral
            ];

            function getBoolProp(player, key, fallback = false) {
              try {
                const v = player.getDynamicProperty(key);
                return typeof v === "boolean" ? v : fallback;
              } catch (_) {
                return fallback;
              }
            }

            function getStringProp(player, key, fallback = "") {
              try {
                const v = player.getDynamicProperty(key);
                return typeof v === "string" ? v : fallback;
              } catch (_) {
                return fallback;
              }
            }

            function setProp(player, key, val) {
              try {
                player.setDynamicProperty(key, val);
              } catch (_) {}
            }

            function openVoiceChatMenu(player, keyLabel) {
              const muted = getBoolProp(player, "mp_vc_muted", false);
              const mode = getStringProp(player, "mp_vc_mode", "Proximity (32m)");
              const hudOn = getBoolProp(player, "mp_vc_hud", true);
              const statusText = muted ? "§cMic DIMATIKAN (Mute)" : "§aMic AKTIF • " + mode;

              const form = new ActionFormData()
                .title(MOD_NAME + " • Menu [" + keyLabel + "]")
                .body("Status Voice Chat saat ini:\n" + statusText + "\n\nCatatan: Bedrock mengatur status ruang & pemain sekitar lewat HUD.")
                .button(muted ? "§aAktifkan Mic (Unmute)" : "§cMatikan Mic (Mute)")
                .button("§bGanti Mode (" + mode + ")")
                .button("§eCek Pemain dalam Jangkauan Suara")
                .button(hudOn ? "§7Sembunyikan Status HUD" : "§aTampilkan Status HUD");

              form.show(player).then((res) => {
                if (res.canceled) return;
                if (res.selection === 0) {
                  const next = !muted;
                  setProp(player, "mp_vc_muted", next);
                  player.playSound("random.click");
                  player.onScreenDisplay.setActionBar(next ? "§c[Voice] Mic Mute" : "§a[Voice] Mic Aktif (" + mode + ")");
                } else if (res.selection === 1) {
                  const modes = ["Proximity (32m)", "Party / Grup", "Whisper (8m)"];
                  const nextMode = modes[(modes.indexOf(mode) + 1) % modes.length];
                  setProp(player, "mp_vc_mode", nextMode);
                  player.playSound("random.orb");
                  player.onScreenDisplay.setActionBar("§b[Voice] Mode: " + nextMode);
                } else if (res.selection === 2) {
                  const pos = player.location;
                  const maxRange = mode.includes("8m") ? 8 : (mode.includes("Party") ? 256 : 32);
                  const nearby = [];
                  for (const other of world.getAllPlayers()) {
                    if (other.id === player.id || other.dimension.id !== player.dimension.id) continue;
                    const dx = other.location.x - pos.x;
                    const dy = other.location.y - pos.y;
                    const dz = other.location.z - pos.z;
                    const dist = Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));
                    if (dist <= maxRange) nearby.push(other.name + " (" + dist + "m)");
                  }
                  player.playSound("note.pling");
                  player.sendMessage(
                    nearby.length > 0
                      ? "§b[Voice] Pemain terhubung (" + mode + "): §f" + nearby.join(", ")
                      : "§e[Voice] Belum ada pemain lain dalam jangkauan " + maxRange + "m."
                  );
                } else if (res.selection === 3) {
                  const nextHud = !hudOn;
                  setProp(player, "mp_vc_hud", nextHud);
                  player.onScreenDisplay.setActionBar(nextHud ? "§a[Voice HUD] Aktif" : "§7[Voice HUD] Disembunyikan");
                }
              });
            }

            function loadWaypoints(player) {
              try {
                const raw = player.getDynamicProperty("mp_waypoints");
                if (typeof raw === "string" && raw.length > 2) return JSON.parse(raw);
              } catch (_) {}
              return [];
            }

            function saveWaypoints(player, list) {
              try {
                player.setDynamicProperty("mp_waypoints", JSON.stringify(list.slice(-6)));
              } catch (_) {}
            }

            function openMapWaypointMenu(player, keyLabel) {
              const pos = player.location;
              const x = Math.floor(pos.x);
              const y = Math.floor(pos.y);
              const z = Math.floor(pos.z);
              const dim = player.dimension.id.replace("minecraft:", "");
              const waypoints = loadWaypoints(player);

              const form = new ActionFormData()
                .title(MOD_NAME + " • Peta [" + keyLabel + "]")
                .body("Koordinat Anda: §a" + x + ", " + y + ", " + z + " §7(" + dim + ")\nWaypoint tersimpan: " + waypoints.length)
                .button("§a+ Simpan Waypoint di Sini (" + x + ", " + y + ", " + z + ")");

              for (const wp of waypoints) {
                form.button("§bTP ke " + wp.name + " (" + wp.x + ", " + wp.y + ", " + wp.z + ")");
              }
              if (waypoints.length > 0) {
                form.button("§cHapus Semua Waypoint");
              }

              form.show(player).then((res) => {
                if (res.canceled) return;
                if (res.selection === 0) {
                  const nextList = [...waypoints, { name: "Titik #" + (waypoints.length + 1), x, y, z, dim }];
                  saveWaypoints(player, nextList);
                  player.playSound("random.levelup");
                  player.sendMessage("§a[Waypoint] Disimpan di " + x + ", " + y + ", " + z + " (" + dim + ")");
                } else if (res.selection <= waypoints.length) {
                  const wp = waypoints[res.selection - 1];
                  try {
                    player.teleport({ x: wp.x + 0.5, y: wp.y, z: wp.z + 0.5 }, { dimension: world.getDimension(wp.dim) });
                    player.playSound("mob.endermen.portal");
                    player.onScreenDisplay.setActionBar("§bTeleport ke " + wp.name + " (" + wp.x + ", " + wp.y + ", " + wp.z + ")");
                  } catch (e) {
                    player.sendMessage("§cGagal teleport ke dimensi " + wp.dim);
                  }
                } else {
                  saveWaypoints(player, []);
                  player.playSound("random.break");
                  player.sendMessage("§e[Waypoint] Semua titik tersimpan dihapus.");
                }
              });
            }

            function openModGuiMenu(player, btn) {
              const form = new ActionFormData()
                .title(MOD_NAME + " • Menu [" + btn.key + "]")
                .body("Pilih item/blok hasil porting atau aksi " + MOD_NAME + ":");

              const itemsShown = MOD_ASSETS.slice(0, 8);
              for (const id of itemsShown) {
                form.button("§aAmbil: §f" + id.split(":")[1]);
              }
              if (MOD_ASSETS.length > 1) {
                form.button("§eAmbil Semua Item & Blok Mod");
              }
              if (MOD_ASSETS.length === 0) {
                form.button("§bAktifkan / Cek Status " + MOD_NAME);
              }

              form.show(player).then((res) => {
                if (res.canceled) return;
                if (MOD_ASSETS.length === 0) {
                  const active = !getBoolProp(player, "mp_toggle_" + btn.key, false);
                  setProp(player, "mp_toggle_" + btn.key, active);
                  player.playSound("random.orb");
                  player.onScreenDisplay.setActionBar((active ? "§a" : "§7") + "[" + btn.key + "] " + MOD_NAME + (active ? " AKTIF" : " NONAKTIF"));
                  return;
                }
                if (res.selection < itemsShown.length) {
                  const target = itemsShown[res.selection];
                  try {
                    player.runCommandAsync("give @s " + target + " 1");
                    player.playSound("random.pop");
                  } catch (_) {}
                } else {
                  for (const id of MOD_ASSETS) {
                    try { player.runCommandAsync("give @s " + id + " 1"); } catch (_) {}
                  }
                  player.sendMessage("§a[" + MOD_NAME + "] §fSemua aset mod dikirim ke inventory.");
                }
              });
            }

            function handleButtonAction(player, btn) {
              if (!btn) return;
              if (btn.category === "VOICE_CHAT") {
                openVoiceChatMenu(player, btn.key);
              } else if (btn.category === "MAP_WAYPOINT") {
                openMapWaypointMenu(player, btn.key);
              } else if (btn.category === "MENU_GUI") {
                openModGuiMenu(player, btn);
              } else {
                const propKey = "mp_state_" + btn.key;
                const nextState = !getBoolProp(player, propKey, false);
                setProp(player, propKey, nextState);
                player.playSound(nextState ? "random.orb" : "random.click");
                player.onScreenDisplay.setActionBar((nextState ? "§a" : "§e") + "[" + btn.key + "] " + btn.title + (nextState ? " • AKTIF" : " • NONAKTIF"));
              }
            }

            world.afterEvents.playerSpawn.subscribe((ev) => {
              if (!ev.initialSpawn) return;
              const player = ev.player;
              system.runTimeout(() => {
                for (const btn of ACTIVE_BUTTONS) {
                  try {
                    player.runCommandAsync("give @s " + btn.id + " 1");
                  } catch (_) {}
                }
                if (ACTIVE_BUTTONS.length > 0) {
                  const labels = ACTIVE_BUTTONS.map((b) => "[" + b.key + "]").join(", ");
                  player.sendMessage("§a[" + MOD_NAME + "] §fGunakan tombol " + labels + " di hotbar untuk membuka menu/fitur mod!");
                }
              }, 20);
            });

            world.afterEvents.itemUse.subscribe((ev) => {
              const id = ev.itemStack?.typeId;
              const player = ev.source;
              if (!id || !player) return;
              const matched = ACTIVE_BUTTONS.find((b) => b.id === id);
              if (matched) handleButtonAction(player, matched);
            });

            system.afterEvents.scriptEventReceive.subscribe((ev) => {
              const player = ev.sourceEntity;
              if (!player) return;
              const matched = ACTIVE_BUTTONS.find((b) => b.eventId === ev.id);
              if (matched) handleButtonAction(player, matched);
            });
        """.trimIndent()
    }

    private fun buildUsageGuideSteps(
        modName: String,
        targetNs: String,
        sampleItemId: String,
        actionButtons: List<BedrockActionButtonSpec>
    ): List<String> = buildList {
        add("Ekspor file .mcaddon (berisi RP + BP sekaligus) atau unduh RP (.mcpack) dan BP (.mcpack) secara terpisah, lalu buka file tersebut dengan Minecraft Bedrock.")
        add("Di Minecraft Bedrock, buka Edit World → aktifkan '$modName [RP]' di tab Resource Packs DAN '$modName [BP]' di tab Behavior Packs secara bersamaan.")
        if (actionButtons.isNotEmpty()) {
            val buttonListLabel = actionButtons.joinToString(", ") { "'${it.title}'" }
            val firstBtn = actionButtons.first()
            add("Masuk ke dalam world: Anda otomatis mendapat tombol penting $buttonListLabel di hotbar. Tekan/klik layar sambil memegang tombol tersebut untuk membuka menu/fitur utamanya secara langsung.")
            add("Jika tombol hilang dari hotbar, ambil lagi di Creative Inventory (tab Equipment) atau ketik /scriptevent ${firstBtn.scriptEventId} di chat.")
        } else {
            add("Mod ini tidak memerlukan tombol keyboard tambahan di hotbar — semua blok, item, dan resepnya langsung aktif di world.")
        }
        add("Untuk mengambil item atau blok hasil porting secara cepat lewat chat/command: /give @s $sampleItemId 1")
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

    fun createKeycapButtonPng(letter: Char, primaryRgb: Int): ByteArray {
        val size = 16
        val raw = ByteArray(size * (1 + size * 4))
        val glyph = when (letter.uppercaseChar()) {
            'A' -> arrayOf(".XXX.", "X...X", "XXXXX", "X...X", "X...X")
            'B' -> arrayOf("XXXX.", "X...X", "XXXX.", "X...X", "XXXX.")
            'C' -> arrayOf(".XXXX", "X....", "X....", "X....", ".XXXX")
            'D' -> arrayOf("XXXX.", "X...X", "X...X", "X...X", "XXXX.")
            'E' -> arrayOf("XXXXX", "X....", "XXXX.", "X....", "XXXXX")
            'F' -> arrayOf("XXXXX", "X....", "XXXX.", "X....", "X....")
            'G' -> arrayOf(".XXXX", "X....", "X..XX", "X...X", ".XXX.")
            'H' -> arrayOf("X...X", "X...X", "XXXXX", "X...X", "X...X")
            'I' -> arrayOf(".XXX.", "..X..", "..X..", "..X..", ".XXX.")
            'J' -> arrayOf("..XXX", "...X.", "...X.", "X..X.", ".XX..")
            'K' -> arrayOf("X...X", "X..X.", "XXX..", "X..X.", "X...X")
            'L' -> arrayOf("X....", "X....", "X....", "X....", "XXXXX")
            'M' -> arrayOf("X...X", "XX.XX", "X.X.X", "X...X", "X...X")
            'N' -> arrayOf("X...X", "XX..X", "X.X.X", "X..XX", "X...X")
            'O' -> arrayOf(".XXX.", "X...X", "X...X", "X...X", ".XXX.")
            'P' -> arrayOf("XXXX.", "X...X", "XXXX.", "X....", "X....")
            'Q' -> arrayOf(".XXX.", "X...X", "X.X.X", "X..X.", ".XX.X")
            'R' -> arrayOf("XXXX.", "X...X", "XXXX.", "X..X.", "X...X")
            'S' -> arrayOf(".XXXX", "X....", ".XXX.", "....X", "XXXX.")
            'T' -> arrayOf("XXXXX", "..X..", "..X..", "..X..", "..X..")
            'U' -> arrayOf("X...X", "X...X", "X...X", "X...X", ".XXX.")
            'V' -> arrayOf("X...X", "X...X", "X...X", ".X.X.", "..X..")
            'W' -> arrayOf("X...X", "X...X", "X.X.X", "XX.XX", "X...X")
            'X' -> arrayOf("X...X", ".X.X.", "..X..", ".X.X.", "X...X")
            'Y' -> arrayOf("X...X", ".X.X.", "..X..", "..X..", "..X..")
            'Z' -> arrayOf("XXXXX", "...X.", "..X..", ".X...", "XXXXX")
            else -> arrayOf(".XXX.", "X...X", "XXXXX", "X...X", "X...X")
        }

        val borderRgb = 0x101822
        val bodyRgb = blend(primaryRgb, 0x16202A, 0.78f)
        val topBevel = blend(primaryRgb, 0xFFFFFF, 0.25f)

        for (y in 0 until size) {
            val rowStart = y * (1 + size * 4)
            raw[rowStart] = 0
            for (x in 0 until size) {
                val px = rowStart + 1 + x * 4
                val inBox = x in 1..14 && y in 1..14
                val isFrame = inBox && (x == 1 || x == 14 || y == 1 || y == 14)
                val isTopBevel = inBox && y == 2 && x in 2..13
                val gx = x - 5
                val gy = y - 5
                val isGlyph = (gy in 0..4 && gx in 0..4 && glyph[gy][gx] == 'X')

                val rgb = when {
                    !inBox -> null
                    isGlyph -> 0xFFFFFF
                    isFrame -> borderRgb
                    isTopBevel -> topBevel
                    else -> primaryRgb.takeIf { x == 2 || y == 13 } ?: bodyRgb
                }
                if (rgb == null) {
                    raw[px] = 0
                    raw[px + 1] = 0
                    raw[px + 2] = 0
                    raw[px + 3] = 0
                } else {
                    raw[px] = ((rgb shr 16) and 0xFF).toByte()
                    raw[px + 1] = ((rgb shr 8) and 0xFF).toByte()
                    raw[px + 2] = (rgb and 0xFF).toByte()
                    raw[px + 3] = 0xFF.toByte()
                }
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
