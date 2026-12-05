package com.example.engine

import android.content.Context
import com.example.model.BlockStateMappingRule
import com.example.model.ItemIdMappingRule
import com.example.model.MappingSchema
import com.example.model.ResourcePathRule
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class MappingSchemaRepository(private val context: Context) {

    private val customSchemaFile: File
        get() = File(context.filesDir, CUSTOM_SCHEMA_FILENAME)

    fun loadSchema(): MappingSchema {
        val raw = if (customSchemaFile.exists()) {
            customSchemaFile.readText(Charsets.UTF_8)
        } else {
            loadDefaultRawJson()
        }
        return runCatching { parseSchema(raw) }.getOrElse {
            parseSchema(loadDefaultRawJson())
        }
    }

    fun loadDefaultRawJson(): String {
        return context.assets.open(ASSET_SCHEMA_FILENAME).bufferedReader(Charsets.UTF_8).use {
            it.readText()
        }
    }

    fun saveCustomSchema(rawJson: String): Result<MappingSchema> {
        return runCatching {
            val parsed = parseSchema(rawJson)
            val pretty = JSONObject(rawJson).toString(2)
            customSchemaFile.writeText(pretty, Charsets.UTF_8)
            parsed.copy(rawJson = pretty)
        }
    }

    fun resetToDefault(): MappingSchema {
        if (customSchemaFile.exists()) {
            customSchemaFile.delete()
        }
        return parseSchema(loadDefaultRawJson())
    }

    fun addItemMapping(current: MappingSchema, newRule: ItemIdMappingRule): Result<MappingSchema> {
        return runCatching {
            val root = JSONObject(current.rawJson)
            val array = root.optJSONArray("item_id_mappings") ?: JSONArray()
            val updatedArray = JSONArray()
            var replaced = false
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                if (obj.optString("java_id") == newRule.javaId) {
                    updatedArray.put(itemRuleToJson(newRule))
                    replaced = true
                } else {
                    updatedArray.put(obj)
                }
            }
            if (!replaced) {
                updatedArray.put(itemRuleToJson(newRule))
            }
            root.put("item_id_mappings", updatedArray)
            val pretty = root.toString(2)
            customSchemaFile.writeText(pretty, Charsets.UTF_8)
            parseSchema(pretty)
        }
    }

    fun addBlockStateMapping(current: MappingSchema, newRule: BlockStateMappingRule): Result<MappingSchema> {
        return runCatching {
            val root = JSONObject(current.rawJson)
            val array = root.optJSONArray("block_state_mappings") ?: JSONArray()
            val updatedArray = JSONArray()
            var replaced = false
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                if (obj.optString("java_property") == newRule.javaProperty) {
                    updatedArray.put(blockStateRuleToJson(newRule))
                    replaced = true
                } else {
                    updatedArray.put(obj)
                }
            }
            if (!replaced) {
                updatedArray.put(blockStateRuleToJson(newRule))
            }
            root.put("block_state_mappings", updatedArray)
            val pretty = root.toString(2)
            customSchemaFile.writeText(pretty, Charsets.UTF_8)
            parseSchema(pretty)
        }
    }

    fun removeItemMapping(current: MappingSchema, javaId: String): Result<MappingSchema> {
        return runCatching {
            val root = JSONObject(current.rawJson)
            val array = root.optJSONArray("item_id_mappings") ?: JSONArray()
            val updatedArray = JSONArray()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                if (obj.optString("java_id") != javaId) {
                    updatedArray.put(obj)
                }
            }
            root.put("item_id_mappings", updatedArray)
            val pretty = root.toString(2)
            customSchemaFile.writeText(pretty, Charsets.UTF_8)
            parseSchema(pretty)
        }
    }

    fun removeBlockStateMapping(current: MappingSchema, javaProperty: String): Result<MappingSchema> {
        return runCatching {
            val root = JSONObject(current.rawJson)
            val array = root.optJSONArray("block_state_mappings") ?: JSONArray()
            val updatedArray = JSONArray()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                if (obj.optString("java_property") != javaProperty) {
                    updatedArray.put(obj)
                }
            }
            root.put("block_state_mappings", updatedArray)
            val pretty = root.toString(2)
            customSchemaFile.writeText(pretty, Charsets.UTF_8)
            parseSchema(pretty)
        }
    }

    private fun itemRuleToJson(rule: ItemIdMappingRule): JSONObject {
        return JSONObject().apply {
            put("java_id", rule.javaId)
            put("bedrock_id", rule.bedrockId)
            put("hand_equipped", rule.handEquipped)
            put("category", rule.category)
        }
    }

    private fun blockStateRuleToJson(rule: BlockStateMappingRule): JSONObject {
        return JSONObject().apply {
            put("java_property", rule.javaProperty)
            put("java_values", JSONArray(rule.javaValues))
            put("bedrock_state_key", rule.bedrockStateKey)
            put("bedrock_state_type", rule.bedrockStateType)
            put("bedrock_values", JSONArray(rule.bedrockValues))
            put("molang_template", rule.molangTemplate)
            val compsObj = JSONObject()
            rule.componentsByValue.forEach { (k, v) ->
                val parsedValue = runCatching { JSONObject(v) }.getOrNull()
                if (parsedValue != null) {
                    compsObj.put(k, parsedValue)
                }
            }
            put("components_by_value", compsObj)
        }
    }

    companion object {
        private const val ASSET_SCHEMA_FILENAME = "java_to_bedrock_mapping.json"
        private const val CUSTOM_SCHEMA_FILENAME = "custom_mapping_schema.json"

        fun parseSchema(rawJson: String): MappingSchema {
            val root = JSONObject(rawJson)
            val rpStruct = root.getJSONObject("resource_pack_structure")
            val rulesJson = rpStruct.optJSONArray("path_rules") ?: JSONArray()
            val pathRules = buildList {
                for (i in 0 until rulesJson.length()) {
                    val obj = rulesJson.getJSONObject(i)
                    add(
                        ResourcePathRule(
                            sourceGlob = obj.optString("source_glob"),
                            bedrockTarget = obj.optString("bedrock_target"),
                            atlas = obj.optString("atlas", "none")
                        )
                    )
                }
            }

            val bsArray = root.optJSONArray("block_state_mappings") ?: JSONArray()
            val blockStateMappings = buildList {
                for (i in 0 until bsArray.length()) {
                    val obj = bsArray.getJSONObject(i)
                    val javaVals = obj.optJSONArray("java_values")?.toStringList().orEmpty()
                    val bedrockVals = obj.optJSONArray("bedrock_values")?.toStringList().orEmpty()
                    val compsObj = obj.optJSONObject("components_by_value")
                    val compsMap = buildMap {
                        if (compsObj != null) {
                            val keys = compsObj.keys()
                            while (keys.hasNext()) {
                                val key = keys.next()
                                put(key, compsObj.getJSONObject(key).toString())
                            }
                        }
                    }
                    add(
                        BlockStateMappingRule(
                            javaProperty = obj.getString("java_property"),
                            javaValues = javaVals,
                            bedrockStateKey = obj.getString("bedrock_state_key"),
                            bedrockStateType = obj.optString("bedrock_state_type", "enum"),
                            bedrockValues = bedrockVals,
                            molangTemplate = obj.optString(
                                "molang_template",
                                "q.block_state('${obj.getString("bedrock_state_key")}') == '{val}'"
                            ),
                            componentsByValue = compsMap
                        )
                    )
                }
            }

            val itemsArray = root.optJSONArray("item_id_mappings") ?: JSONArray()
            val itemIdMappings = buildList {
                for (i in 0 until itemsArray.length()) {
                    val obj = itemsArray.getJSONObject(i)
                    add(
                        ItemIdMappingRule(
                            javaId = obj.getString("java_id"),
                            bedrockId = obj.getString("bedrock_id"),
                            handEquipped = obj.optBoolean("hand_equipped", false),
                            category = obj.optString("category", "items")
                        )
                    )
                }
            }

            val hintsObj = root.optJSONObject("model_parent_hints")
            val handEquippedParents = buildSet {
                if (hintsObj != null) {
                    val keys = hintsObj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val hint = hintsObj.optJSONObject(key)
                        if (hint?.optBoolean("hand_equipped", false) == true) {
                            add(key)
                        }
                    }
                }
                if (isEmpty()) {
                    add("minecraft:item/handheld")
                    add("item/handheld")
                }
            }

            return MappingSchema(
                schemaVersion = root.optString("schema_version", "1.0.0"),
                bedrockFormatVersion = root.optString("bedrock_format_version", "1.21.40"),
                manifestPath = rpStruct.optString("manifest_path", "manifest.json"),
                packIconPath = rpStruct.optString("pack_icon_path", "pack_icon.png"),
                terrainTextureAtlas = rpStruct.optString("terrain_texture_atlas", "textures/terrain_texture.json"),
                itemTextureAtlas = rpStruct.optString("item_texture_atlas", "textures/item_texture.json"),
                blocksRegistry = rpStruct.optString("blocks_registry", "blocks.json"),
                langIndex = rpStruct.optString("lang_index", "texts/languages.json"),
                langDir = rpStruct.optString("lang_dir", "texts/"),
                pathRules = pathRules,
                blockStateMappings = blockStateMappings,
                itemIdMappings = itemIdMappings,
                handEquippedParents = handEquippedParents,
                rawJson = root.toString(2)
            )
        }

        private fun JSONArray.toStringList(): List<String> = buildList {
            for (i in 0 until length()) {
                add(getString(i))
            }
        }
    }
}
