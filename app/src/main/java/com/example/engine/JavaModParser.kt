package com.example.engine

import com.example.model.JavaBlockModelDefinition
import com.example.model.JavaBlockStateDefinition
import com.example.model.JavaItemModelDefinition
import com.example.model.JavaModArchive
import com.example.model.JavaRecipeDefinition
import com.example.model.JavaTextureAsset
import com.example.model.ModLoaderType
import com.example.model.TextureCategory
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

class JavaModParser {

    fun parse(
        inputStream: InputStream,
        fileName: String,
        fileSizeBytes: Long,
        isSampleFixture: Boolean = false
    ): JavaModArchive {
        var modId = ""
        var modName = ""
        var version = "1.0.0"
        var description = ""
        val authors = mutableListOf<String>()
        var loaderType = ModLoaderType.UNKNOWN
        var detectedClassCount = 0
        var totalZipEntries = 0

        val blockStates = mutableListOf<JavaBlockStateDefinition>()
        val blockModels = mutableListOf<JavaBlockModelDefinition>()
        val itemModels = mutableListOf<JavaItemModelDefinition>()
        val textures = mutableListOf<JavaTextureAsset>()
        val langEntries = linkedMapOf<String, String>()
        val recipes = mutableListOf<JavaRecipeDefinition>()

        val detectedNamespaces = linkedSetOf<String>()

        ZipInputStream(inputStream.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    totalZipEntries++
                    val path = entry.name.trimStart('/')

                    when {
                        path.endsWith(".class") -> {
                            detectedClassCount++
                        }
                        path == "fabric.mod.json" -> {
                            val text = readEntryBytes(zip).toString(Charsets.UTF_8)
                            loaderType = ModLoaderType.FABRIC
                            parseFabricMetadata(text)?.let { meta ->
                                if (meta.id.isNotBlank()) modId = meta.id
                                if (meta.name.isNotBlank()) modName = meta.name
                                if (meta.version.isNotBlank()) version = meta.version
                                if (meta.description.isNotBlank()) description = meta.description
                                authors.addAll(meta.authors)
                            }
                        }
                        path == "META-INF/neoforge.mods.toml" || path == "META-INF/mods.toml" -> {
                            val text = readEntryBytes(zip).toString(Charsets.UTF_8)
                            loaderType = if (path.contains("neoforge")) ModLoaderType.NEOFORGE else ModLoaderType.FORGE
                            parseModsToml(text)?.let { meta ->
                                if (meta.id.isNotBlank() && modId.isBlank()) modId = meta.id
                                if (meta.name.isNotBlank() && modName.isBlank()) modName = meta.name
                                if (meta.version.isNotBlank()) version = meta.version
                                if (meta.description.isNotBlank()) description = meta.description
                                authors.addAll(meta.authors)
                            }
                        }
                        path == "pack.mcmeta" -> {
                            val text = readEntryBytes(zip).toString(Charsets.UTF_8)
                            if (loaderType == ModLoaderType.UNKNOWN) {
                                loaderType = ModLoaderType.RESOURCE_PACK
                            }
                            runCatching {
                                val packObj = JSONObject(text).optJSONObject("pack")
                                val desc = packObj?.opt("description")?.toString().orEmpty()
                                if (description.isBlank() && desc.isNotBlank()) {
                                    description = desc
                                }
                            }
                        }
                        path == "pack.png" || path.endsWith("/icon.png") -> {
                            val bytes = readEntryBytes(zip)
                            val (w, h) = readPngDimensions(bytes)
                            textures.add(
                                JavaTextureAsset(
                                    id = "pack_icon",
                                    namespace = "pack",
                                    name = "pack_icon",
                                    category = TextureCategory.PACK_ICON,
                                    sourcePath = path,
                                    targetBedrockPath = "pack_icon.png",
                                    width = w,
                                    height = h,
                                    pngBytes = bytes
                                )
                            )
                        }
                        path.startsWith("assets/") && path.endsWith(".json") -> {
                            val parts = path.split("/")
                            if (parts.size >= 4) {
                                val ns = parts[1]
                                if (ns != "minecraft") detectedNamespaces.add(ns)
                                val folder = parts[2]
                                val subPath = parts.drop(3).joinToString("/")
                                val text = readEntryBytes(zip).toString(Charsets.UTF_8)

                                when (folder) {
                                    "blockstates" -> {
                                        val blockId = subPath.removeSuffix(".json")
                                        parseBlockState(ns, blockId, path, text)?.let {
                                            blockStates.add(it)
                                        }
                                    }
                                    "models" -> {
                                        if (subPath.startsWith("block/")) {
                                            val blockId = subPath.removePrefix("block/").removeSuffix(".json")
                                            parseBlockModel(ns, blockId, path, text)?.let {
                                                blockModels.add(it)
                                            }
                                        } else if (subPath.startsWith("item/")) {
                                            val itemId = subPath.removePrefix("item/").removeSuffix(".json")
                                            parseItemModel(ns, itemId, path, text)?.let {
                                                itemModels.add(it)
                                            }
                                        }
                                    }
                                    "lang" -> {
                                        if (subPath.equals("en_us.json", ignoreCase = true) ||
                                            langEntries.isEmpty()
                                        ) {
                                            parseLangJson(text, langEntries)
                                        }
                                    }
                                }
                            }
                        }
                        path.startsWith("assets/") && path.endsWith(".png") -> {
                            val parts = path.split("/")
                            if (parts.size >= 5 && parts[2] == "textures") {
                                val ns = parts[1]
                                if (ns != "minecraft") detectedNamespaces.add(ns)
                                val subFolder = parts[3]
                                val fileLeaf = parts.drop(4).joinToString("_").removeSuffix(".png")
                                val bytes = readEntryBytes(zip)
                                val (w, h) = readPngDimensions(bytes)

                                val category = when (subFolder) {
                                    "block", "blocks" -> TextureCategory.BLOCK
                                    "item", "items" -> TextureCategory.ITEM
                                    "entity" -> TextureCategory.ENTITY
                                    "gui" -> TextureCategory.GUI
                                    else -> TextureCategory.BLOCK
                                }
                                val targetPath = when (category) {
                                    TextureCategory.BLOCK -> "textures/blocks/${ns}_${fileLeaf}.png"
                                    TextureCategory.ITEM -> "textures/items/${ns}_${fileLeaf}.png"
                                    TextureCategory.ENTITY -> "textures/entity/$ns/${fileLeaf}.png"
                                    TextureCategory.GUI -> "textures/ui/$ns/${fileLeaf}.png"
                                    TextureCategory.PACK_ICON -> "pack_icon.png"
                                }
                                textures.add(
                                    JavaTextureAsset(
                                        id = "$ns:$fileLeaf",
                                        namespace = ns,
                                        name = fileLeaf,
                                        category = category,
                                        sourcePath = path,
                                        targetBedrockPath = targetPath,
                                        width = w,
                                        height = h,
                                        pngBytes = bytes
                                    )
                                )
                            }
                        }
                        path.startsWith("data/") && path.endsWith(".json") -> {
                            val parts = path.split("/")
                            if (parts.size >= 4 && (parts[2] == "recipes" || parts[2] == "recipe")) {
                                val ns = parts[1]
                                if (ns != "minecraft") detectedNamespaces.add(ns)
                                val recipeId = parts.drop(3).joinToString("_").removeSuffix(".json")
                                val text = readEntryBytes(zip).toString(Charsets.UTF_8)
                                val recipeType = runCatching {
                                    JSONObject(text).optString("type", "unknown")
                                }.getOrDefault("unknown")
                                recipes.add(
                                    JavaRecipeDefinition(
                                        namespace = ns,
                                        recipeId = recipeId,
                                        sourcePath = path,
                                        recipeType = recipeType,
                                        rawJson = text
                                    )
                                )
                            }
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val resolvedModId = modId.ifBlank {
            detectedNamespaces.firstOrNull() ?: sanitizeIdentifier(fileName.substringBeforeLast('.'))
        }
        val resolvedName = modName.ifBlank {
            resolvedModId.replace('_', ' ').replaceFirstChar { it.uppercase() }
        }
        val resolvedDesc = description.ifBlank {
            "Arsip mod Java ($totalZipEntries entri ZIP, $detectedClassCount class terdeteksi)."
        }

        return JavaModArchive(
            fileName = fileName,
            fileSizeBytes = fileSizeBytes,
            modId = sanitizeIdentifier(resolvedModId),
            modName = resolvedName,
            version = version,
            description = resolvedDesc,
            authors = authors.distinct(),
            loaderType = loaderType,
            detectedClassCount = detectedClassCount,
            totalZipEntries = totalZipEntries,
            blockStates = blockStates,
            blockModels = blockModels,
            itemModels = itemModels,
            textures = textures,
            langEntries = langEntries,
            recipes = recipes,
            isSampleFixture = isSampleFixture
        )
    }

    private data class ParsedModMeta(
        val id: String,
        val name: String,
        val version: String,
        val description: String,
        val authors: List<String>
    )

    private fun parseFabricMetadata(jsonText: String): ParsedModMeta? = runCatching {
        val obj = JSONObject(jsonText)
        val authorsList = mutableListOf<String>()
        val authorsJson = obj.optJSONArray("authors")
        if (authorsJson != null) {
            for (i in 0 until authorsJson.length()) {
                val item = authorsJson.get(i)
                when (item) {
                    is String -> authorsList.add(item)
                    is JSONObject -> item.optString("name").takeIf { it.isNotBlank() }?.let { authorsList.add(it) }
                }
            }
        }
        ParsedModMeta(
            id = obj.optString("id"),
            name = obj.optString("name"),
            version = obj.optString("version", "1.0.0"),
            description = obj.optString("description"),
            authors = authorsList
        )
    }.getOrNull()

    private fun parseModsToml(tomlText: String): ParsedModMeta? = runCatching {
        var modId = ""
        var displayName = ""
        var version = "1.0.0"
        var authors = ""
        var description = ""
        var inDescription = false
        val descBuilder = StringBuilder()

        tomlText.lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (inDescription) {
                if (line.endsWith("'''") || line.endsWith("\"\"\"")) {
                    descBuilder.append(line.dropLast(3))
                    description = descBuilder.toString().trim()
                    inDescription = false
                } else {
                    descBuilder.appendLine(rawLine)
                }
                return@forEach
            }
            if (line.startsWith("#") || !line.contains("=")) return@forEach
            val key = line.substringBefore("=").trim()
            val value = line.substringAfter("=").trim()
            when (key) {
                "modId" -> modId = value.trim('"', '\'')
                "displayName" -> displayName = value.trim('"', '\'')
                "version" -> {
                    val v = value.trim('"', '\'')
                    if (!v.contains("file.jarVersion")) version = v
                }
                "authors" -> authors = value.trim('"', '\'')
                "description" -> {
                    if (value.startsWith("'''") || value.startsWith("\"\"\"")) {
                        val stripped = value.drop(3)
                        if (stripped.endsWith("'''") || stripped.endsWith("\"\"\"")) {
                            description = stripped.dropLast(3).trim()
                        } else {
                            descBuilder.appendLine(stripped)
                            inDescription = true
                        }
                    } else {
                        description = value.trim('"', '\'')
                    }
                }
            }
        }
        ParsedModMeta(
            id = modId,
            name = displayName,
            version = version,
            description = description,
            authors = authors.split(",").map { it.trim() }.filter { it.isNotBlank() }
        )
    }.getOrNull()

    private fun parseBlockState(
        ns: String,
        blockId: String,
        sourcePath: String,
        jsonText: String
    ): JavaBlockStateDefinition? = runCatching {
        val root = JSONObject(jsonText)
        val variantKeys = mutableListOf<String>()
        val properties = linkedMapOf<String, MutableSet<String>>()
        val models = linkedSetOf<String>()

        val variantsObj = root.optJSONObject("variants")
        if (variantsObj != null) {
            val keys = variantsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                variantKeys.add(key)
                if (key.isNotBlank()) {
                    key.split(",").forEach { pair ->
                        val propName = pair.substringBefore("=", "").trim()
                        val propVal = pair.substringAfter("=", "").trim()
                        if (propName.isNotEmpty() && propVal.isNotEmpty()) {
                            properties.getOrPut(propName) { linkedSetOf() }.add(propVal)
                        }
                    }
                }
                extractModelRef(variantsObj.opt(key), models)
            }
        }

        val multipart = root.optJSONArray("multipart")
        if (multipart != null) {
            for (i in 0 until multipart.length()) {
                val part = multipart.optJSONObject(i) ?: continue
                variantKeys.add("multipart[$i]")
                val whenObj = part.optJSONObject("when")
                whenObj?.keys()?.forEach { k ->
                    if (k != "OR" && k != "AND") {
                        properties.getOrPut(k) { linkedSetOf() }
                            .addAll(whenObj.optString(k).split("|"))
                    }
                }
                extractModelRef(part.opt("apply"), models)
            }
        }

        JavaBlockStateDefinition(
            namespace = ns,
            blockId = blockId,
            sourcePath = sourcePath,
            rawJson = jsonText,
            variantKeys = variantKeys,
            detectedProperties = properties,
            referencedModels = models.toList()
        )
    }.getOrNull()

    private fun extractModelRef(node: Any?, out: MutableSet<String>) {
        when (node) {
            is JSONObject -> node.optString("model").takeIf { it.isNotBlank() }?.let { out.add(it) }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    extractModelRef(node.opt(i), out)
                }
            }
        }
    }

    private fun parseBlockModel(
        ns: String,
        blockId: String,
        sourcePath: String,
        jsonText: String
    ): JavaBlockModelDefinition? = runCatching {
        val obj = JSONObject(jsonText)
        val texturesObj = obj.optJSONObject("textures")
        val map = linkedMapOf<String, String>()
        if (texturesObj != null) {
            val keys = texturesObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = texturesObj.optString(k)
            }
        }
        JavaBlockModelDefinition(
            namespace = ns,
            blockId = blockId,
            sourcePath = sourcePath,
            parentModel = obj.optString("parent").takeIf { it.isNotBlank() },
            texturesBySlot = map,
            rawJson = jsonText
        )
    }.getOrNull()

    private fun parseItemModel(
        ns: String,
        itemId: String,
        sourcePath: String,
        jsonText: String
    ): JavaItemModelDefinition? = runCatching {
        val obj = JSONObject(jsonText)
        val texturesObj = obj.optJSONObject("textures")
        val refs = mutableListOf<String>()
        if (texturesObj != null) {
            val keys = texturesObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                refs.add(texturesObj.optString(k))
            }
        }
        JavaItemModelDefinition(
            namespace = ns,
            itemId = itemId,
            sourcePath = sourcePath,
            parentModel = obj.optString("parent").takeIf { it.isNotBlank() },
            textureReferences = refs,
            rawJson = jsonText
        )
    }.getOrNull()

    private fun parseLangJson(jsonText: String, out: MutableMap<String, String>) {
        runCatching {
            val obj = JSONObject(jsonText)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k] = obj.optString(k)
            }
        }
    }

    private fun readEntryBytes(zip: ZipInputStream): ByteArray {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var read = zip.read(chunk)
        while (read != -1) {
            buffer.write(chunk, 0, read)
            read = zip.read(chunk)
        }
        return buffer.toByteArray()
    }

    companion object {
        fun readPngDimensions(bytes: ByteArray): Pair<Int, Int> {
            // PNG header: 8-byte signature + 4-byte chunk length + 'IHDR' + 4-byte width + 4-byte height
            if (bytes.size >= 24 &&
                bytes[0] == 0x89.toByte() &&
                bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() &&
                bytes[3] == 0x47.toByte()
            ) {
                val w = ((bytes[16].toInt() and 0xFF) shl 24) or
                    ((bytes[17].toInt() and 0xFF) shl 16) or
                    ((bytes[18].toInt() and 0xFF) shl 8) or
                    (bytes[19].toInt() and 0xFF)
                val h = ((bytes[20].toInt() and 0xFF) shl 24) or
                    ((bytes[21].toInt() and 0xFF) shl 16) or
                    ((bytes[22].toInt() and 0xFF) shl 8) or
                    (bytes[23].toInt() and 0xFF)
                return w to h
            }
            return 16 to 16
        }

        fun sanitizeIdentifier(raw: String): String {
            return raw.lowercase()
                .replace(Regex("[^a-z0-9_]+"), "_")
                .trim('_')
                .ifBlank { "custom_mod" }
        }
    }
}
