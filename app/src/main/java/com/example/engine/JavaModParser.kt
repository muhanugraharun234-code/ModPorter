package com.example.engine

import com.example.model.JavaBlockModelDefinition
import com.example.model.JavaBlockStateDefinition
import com.example.model.JavaItemModelDefinition
import com.example.model.JavaKeybindDefinition
import com.example.model.JavaModArchive
import com.example.model.JavaRecipeDefinition
import com.example.model.JavaTextureAsset
import com.example.model.KeybindActionCategory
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
        var hasEnUsLang = false
        val recipes = mutableListOf<JavaRecipeDefinition>()
        val classKeySignals = mutableListOf<ClassKeySignal>()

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
                            val bytes = readEntryBytes(zip, maxBytes = 262_144)
                            classKeySignals.addAll(extractClassKeySignals(path, bytes))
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
                                        if (subPath.equals("en_us.json", ignoreCase = true)) {
                                            langEntries.clear()
                                            parseLangJson(text, langEntries)
                                            hasEnUsLang = true
                                        } else if (!hasEnUsLang && langEntries.isEmpty()) {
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
        val detectedKeybinds = resolveKeybinds(
            modId = sanitizeIdentifier(resolvedModId),
            modName = resolvedName,
            langEntries = langEntries,
            classSignals = classKeySignals
        )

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
            detectedKeybinds = detectedKeybinds,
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

    private fun readEntryBytes(zip: ZipInputStream, maxBytes: Int = Int.MAX_VALUE): ByteArray {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var total = 0
        var read = zip.read(chunk)
        while (read != -1 && total < maxBytes) {
            val toWrite = minOf(read, maxBytes - total)
            buffer.write(chunk, 0, toWrite)
            total += toWrite
            read = if (total < maxBytes) zip.read(chunk) else -1
        }
        return buffer.toByteArray()
    }

    data class ClassKeySignal(
        val classPath: String,
        val keyLetter: String?,
        val translationKeyHint: String?
    )

    companion object {
        private val IGNORED_KEY_NAMES = setOf(
            "UNKNOWN", "ESCAPE", "ENTER", "KP_ENTER", "SPACE", "TAB", "BACKSPACE",
            "LEFT_SHIFT", "RIGHT_SHIFT", "LEFT_CONTROL", "RIGHT_CONTROL",
            "LEFT_ALT", "RIGHT_ALT", "LEFT_SUPER", "RIGHT_SUPER", "CAPS_LOCK"
        )

        private val SECONDARY_KEY_HINTS = listOf(
            "hide", "whisper", "adjust", "volume", "debug", "zoom_in", "zoom_out",
            "overlay", "ptt", "push_to_talk", "speak", "disable", "hud", "screenshot",
            "reload", "group", "preset", "pan_", "minimap_size", "toggle_tracking"
        )

        private val PRIMARY_KEY_HINTS = listOf(
            "gui", "menu", "open", "settings", "config", "voicechat", "voice",
            "map", "minimap", "waypoint", "journeymap", "backpack", "bag",
            "skill", "ability", "quest", "book", "panel", "main"
        )

        private val GLFW_REGEX = Regex("GLFW_KEY_([A-Z0-9_]+)")
        private val KEY_SYM_REGEX = Regex("(?:KEY_|VK_)([A-Z])(?![A-Z0-9_])")
        private val TRANS_KEY_REGEX = Regex("key\\.[a-z0-9_]+(?:\\.[a-z0-9_]+)+")

        fun extractClassKeySignals(classPath: String, bytes: ByteArray): List<ClassKeySignal> {
            if (bytes.isEmpty()) return emptyList()
            val text = extractAsciiRuns(bytes)
            if (text.isEmpty()) return emptyList()

            val hasKeyContext = text.contains("GLFW_KEY_") ||
                text.contains("KeyMapping") ||
                text.contains("KeyBinding") ||
                text.contains("KEYSYM") ||
                text.contains("key.")

            if (!hasKeyContext) return emptyList()

            val foundLetters = linkedSetOf<String>()
            GLFW_REGEX.findAll(text).forEach { match ->
                val raw = match.groupValues[1]
                if (raw !in IGNORED_KEY_NAMES && raw.length == 1 && raw[0] in 'A'..'Z') {
                    foundLetters.add(raw)
                }
            }
            if (text.contains("KeyMapping") || text.contains("KeyBinding") || text.contains("KEYSYM")) {
                KEY_SYM_REGEX.findAll(text).forEach { match ->
                    val letter = match.groupValues[1]
                    if (letter.length == 1 && letter[0] in 'A'..'Z') {
                        foundLetters.add(letter)
                    }
                }
            }

            val foundTransKeys = linkedSetOf<String>()
            TRANS_KEY_REGEX.findAll(text).forEach { match ->
                val key = match.value
                if (!key.startsWith("key.categories.") &&
                    !key.startsWith("key.category.") &&
                    !key.startsWith("key.keyboard.") &&
                    !key.startsWith("key.mouse.")
                ) {
                    foundTransKeys.add(key)
                }
            }

            if (foundLetters.isEmpty() && foundTransKeys.isEmpty()) return emptyList()

            val signals = mutableListOf<ClassKeySignal>()
            if (foundTransKeys.isNotEmpty() && foundLetters.isNotEmpty()) {
                val lettersList = foundLetters.toList()
                val keysList = foundTransKeys.toList()
                keysList.forEachIndexed { idx, tKey ->
                    val pairedLetter = lettersList.getOrNull(idx) ?: lettersList.firstOrNull()
                    signals.add(ClassKeySignal(classPath, pairedLetter, tKey))
                }
            } else if (foundTransKeys.isNotEmpty()) {
                foundTransKeys.forEach { tKey ->
                    signals.add(ClassKeySignal(classPath, null, tKey))
                }
            } else {
                foundLetters.forEach { letter ->
                    signals.add(ClassKeySignal(classPath, letter, null))
                }
            }
            return signals
        }

        private fun extractAsciiRuns(bytes: ByteArray): String {
            val sb = StringBuilder(bytes.size / 3)
            var runLen = 0
            val current = StringBuilder()
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                if (c in 32..126) {
                    current.append(c.toChar())
                    runLen++
                } else {
                    if (runLen >= 4) {
                        sb.append(current).append('\n')
                    }
                    current.setLength(0)
                    runLen = 0
                }
            }
            if (runLen >= 4) sb.append(current)
            return sb.toString()
        }

        fun resolveKeybinds(
            modId: String,
            modName: String,
            langEntries: Map<String, String>,
            classSignals: List<ClassKeySignal>
        ): List<JavaKeybindDefinition> {
            val langKeys = langEntries.entries
                .filter { (k, _) ->
                    k.startsWith("key.") &&
                        !k.startsWith("key.categories.") &&
                        !k.startsWith("key.category.") &&
                        !k.startsWith("key.keyboard.") &&
                        !k.startsWith("key.mouse.")
                }

            val signalsByTransKey = classSignals
                .filter { !it.translationKeyHint.isNullOrBlank() }
                .groupBy { it.translationKeyHint!! }

            val allTransKeys = linkedSetOf<String>().apply {
                langKeys.forEach { add(it.key) }
                signalsByTransKey.keys.forEach { add(it) }
            }

            val rawCandidates = mutableListOf<JavaKeybindDefinition>()

            allTransKeys.forEach { transKey ->
                val rawLabel = langEntries[transKey]?.takeIf { it.isNotBlank() }
                    ?: prettifyTranslationKey(transKey)
                val classLetter = signalsByTransKey[transKey]
                    ?.firstOrNull { !it.keyLetter.isNullOrBlank() }
                    ?.keyLetter
                val classHint = signalsByTransKey[transKey]?.firstOrNull()?.classPath ?: "lang/*.json"
                val suggestedLetter = classLetter ?: inferKeyLetter(transKey, rawLabel, modId)
                val category = classifyCategory(transKey, rawLabel, modId, modName)
                val essentialScore = scoreEssentialKeybind(transKey, rawLabel, category)
                rawCandidates.add(
                    JavaKeybindDefinition(
                        id = sanitizeIdentifier("key_${suggestedLetter.lowercase()}_${transKey.substringAfterLast('.')}"),
                        translationKey = transKey,
                        label = rawLabel,
                        suggestedKey = suggestedLetter,
                        actionCategory = category,
                        isEssential = essentialScore >= 85,
                        sourceHint = classHint
                    )
                )
            }

            // If no translation keys exist, use raw GLFW_KEY_* found inside keybind classes
            if (rawCandidates.isEmpty()) {
                val classLetters = classSignals.mapNotNull { sig ->
                    sig.keyLetter?.let { it to sig.classPath }
                }.distinctBy { it.first }
                classLetters.forEachIndexed { idx, (letter, classPath) ->
                    val category = classifyCategory(classPath, modName, modId, modName)
                    val label = when (category) {
                        KeybindActionCategory.VOICE_CHAT -> "Menu Voice Chat [$letter]"
                        KeybindActionCategory.MAP_WAYPOINT -> "Peta & Waypoint [$letter]"
                        else -> "Menu $modName [$letter]"
                    }
                    rawCandidates.add(
                        JavaKeybindDefinition(
                            id = sanitizeIdentifier("key_${letter.lowercase()}_class"),
                            translationKey = "key.$modId.action_${letter.lowercase()}",
                            label = label,
                            suggestedKey = letter,
                            actionCategory = category,
                            isEssential = idx == 0,
                            sourceHint = classPath.substringAfterLast('/')
                        )
                    )
                }
            }

            if (rawCandidates.isEmpty()) return emptyList()

            // Deduplicate by key letter, keeping highest-priority essential definition per letter
            val deduped = rawCandidates
                .sortedByDescending { scoreEssentialKeybind(it.translationKey, it.label, it.actionCategory) }
                .distinctBy { it.suggestedKey }
                .toMutableList()

            // Guarantee at least 1 essential button if keybinds were detected, and cap defaults to 2 essential buttons
            val essentialCount = deduped.count { it.isEssential }
            if (essentialCount == 0 && deduped.isNotEmpty()) {
                deduped[0] = deduped[0].copy(isEssential = true)
            } else if (essentialCount > 2) {
                var kept = 0
                for (i in deduped.indices) {
                    if (deduped[i].isEssential) {
                        if (kept < 2) {
                            kept++
                        } else {
                            deduped[i] = deduped[i].copy(isEssential = false)
                        }
                    }
                }
            }

            return deduped.sortedByDescending { it.isEssential }
        }

        private fun classifyCategory(
            keyOrPath: String,
            label: String,
            modId: String,
            modName: String
        ): KeybindActionCategory {
            val hay = "$keyOrPath $label $modId $modName".lowercase()
            return when {
                hay.contains("voice") || hay.contains("mic") || hay.contains("mute") || hay.contains("ptt") || hay.contains("speak") ->
                    KeybindActionCategory.VOICE_CHAT
                hay.contains("map") || hay.contains("waypoint") || hay.contains("journey") || hay.contains("xaero") ->
                    KeybindActionCategory.MAP_WAYPOINT
                hay.contains("gui") || hay.contains("menu") || hay.contains("config") || hay.contains("setting") || hay.contains("open") ->
                    KeybindActionCategory.MENU_GUI
                hay.contains("toggle") || hay.contains("hide") || hay.contains("zoom") || hay.contains("hud") ->
                    KeybindActionCategory.UTILITY_TOGGLE
                else -> KeybindActionCategory.ACTION_TRIGGER
            }
        }

        private fun scoreEssentialKeybind(
            transKey: String,
            label: String,
            category: KeybindActionCategory
        ): Int {
            val leafAndLabel = "${transKey.substringAfterLast('.')} $label".lowercase()
            if (SECONDARY_KEY_HINTS.any { leafAndLabel.contains(it) }) return 10
            var score = when (category) {
                KeybindActionCategory.MENU_GUI -> 85
                KeybindActionCategory.VOICE_CHAT -> 65
                KeybindActionCategory.MAP_WAYPOINT -> 75
                KeybindActionCategory.ACTION_TRIGGER -> 55
                KeybindActionCategory.UTILITY_TOGGLE -> 25
            }
            if (PRIMARY_KEY_HINTS.any { leafAndLabel.contains(it) }) score += 25
            // Root key like "key.voicechat" or "key.modid.gui" gets top boost
            if (transKey.count { it == '.' } <= 1 || transKey.endsWith(".gui") || transKey.endsWith(".menu") || transKey.endsWith(".open")) {
                score += 20
            }
            return score
        }

        private fun inferKeyLetter(transKey: String, label: String, modId: String): String {
            val hay = "$transKey $label $modId".lowercase()
            return when {
                hay.contains("voice") || hay.contains("gui") -> "V"
                hay.contains("waypoint") || hay.contains("journey") -> "J"
                hay.contains("map") -> "M"
                hay.contains("mute") -> "M"
                hay.contains("menu") || hay.contains("config") -> "M"
                hay.contains("backpack") || hay.contains("bag") -> "B"
                hay.contains("quest") -> "Q"
                hay.contains("skill") || hay.contains("ability") -> "K"
                hay.contains("reload") -> "R"
                else -> {
                    val tail = transKey.substringAfterLast('.').firstOrNull { it in 'a'..'z' }
                    tail?.uppercase() ?: "V"
                }
            }
        }

        private fun prettifyTranslationKey(transKey: String): String {
            return transKey.substringAfterLast('.')
                .split('_', '-')
                .filter { it.isNotBlank() }
                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                .ifBlank { "Menu Mod" }
        }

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
