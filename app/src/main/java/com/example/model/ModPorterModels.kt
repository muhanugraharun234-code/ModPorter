package com.example.model

enum class ModLoaderType(val displayName: String) {
    FABRIC("Fabric"),
    FORGE("Forge"),
    NEOFORGE("NeoForge"),
    RESOURCE_PACK("Resource/Data Pack"),
    UNKNOWN("Java Archive")
}

enum class TextureCategory(val label: String, val bedrockFolder: String) {
    BLOCK("Blok", "textures/blocks"),
    ITEM("Item", "textures/items"),
    ENTITY("Entitas", "textures/entity"),
    GUI("GUI", "textures/ui"),
    PACK_ICON("Ikon Pack", "")
}

enum class ExportPackageFormat(val extension: String, val label: String, val subtitle: String) {
    MCADDON("mcaddon", ".mcaddon", "Bundel lengkap RP + BP (disarankan agar mod berfungsi penuh)"),
    MCPACK("mcpack", ".mcpack", "Ekspor terpisah Resource Pack & Behavior Pack (.mcpack)")
}

enum class ExportBundleTarget(val suffix: String, val extension: String, val label: String) {
    UNIFIED_MCADDON("", "mcaddon", "Bundel RP + BP (.mcaddon)"),
    RP_MCPACK("_RP", "mcpack", "Resource Pack (.mcpack)"),
    BP_MCPACK("_BP", "mcpack", "Behavior Pack (.mcpack)")
}

enum class KeybindActionCategory(val label: String) {
    MENU_GUI("Menu & GUI"),
    VOICE_CHAT("Voice Chat"),
    MAP_WAYPOINT("Peta & Waypoint"),
    ACTION_TRIGGER("Aksi Utama"),
    UTILITY_TOGGLE("Utilitas")
}

data class JavaKeybindDefinition(
    val id: String,
    val translationKey: String,
    val label: String,
    val suggestedKey: String,
    val actionCategory: KeybindActionCategory,
    val isEssential: Boolean,
    val sourceHint: String = ""
)

data class BedrockActionButtonSpec(
    val id: String,
    val javaKeyLabel: String,
    val bedrockItemId: String,
    val title: String,
    val description: String,
    val scriptEventId: String,
    val actionCategory: KeybindActionCategory = KeybindActionCategory.MENU_GUI,
    val isEssential: Boolean = true
)

data class JavaBlockStateDefinition(
    val namespace: String,
    val blockId: String,
    val sourcePath: String,
    val rawJson: String,
    val variantKeys: List<String>,
    val detectedProperties: Map<String, Set<String>>,
    val referencedModels: List<String>
)

data class JavaItemModelDefinition(
    val namespace: String,
    val itemId: String,
    val sourcePath: String,
    val parentModel: String?,
    val textureReferences: List<String>,
    val rawJson: String
)

data class JavaBlockModelDefinition(
    val namespace: String,
    val blockId: String,
    val sourcePath: String,
    val parentModel: String?,
    val texturesBySlot: Map<String, String>,
    val rawJson: String
)

data class JavaTextureAsset(
    val id: String,
    val namespace: String,
    val name: String,
    val category: TextureCategory,
    val sourcePath: String,
    val targetBedrockPath: String,
    val width: Int,
    val height: Int,
    val pngBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is JavaTextureAsset) return false
        return id == other.id && sourcePath == other.sourcePath && pngBytes.contentEquals(other.pngBytes)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + sourcePath.hashCode()
        result = 31 * result + pngBytes.contentHashCode()
        return result
    }
}

data class JavaRecipeDefinition(
    val namespace: String,
    val recipeId: String,
    val sourcePath: String,
    val recipeType: String,
    val rawJson: String
)

data class JavaModArchive(
    val fileName: String,
    val fileSizeBytes: Long,
    val modId: String,
    val modName: String,
    val version: String,
    val description: String,
    val authors: List<String>,
    val loaderType: ModLoaderType,
    val detectedClassCount: Int,
    val totalZipEntries: Int,
    val blockStates: List<JavaBlockStateDefinition>,
    val blockModels: List<JavaBlockModelDefinition>,
    val itemModels: List<JavaItemModelDefinition>,
    val textures: List<JavaTextureAsset>,
    val langEntries: Map<String, String>,
    val recipes: List<JavaRecipeDefinition>,
    val detectedKeybinds: List<JavaKeybindDefinition> = emptyList(),
    val isSampleFixture: Boolean = false
)

data class ResourcePathRule(
    val sourceGlob: String,
    val bedrockTarget: String,
    val atlas: String
)

data class BlockStateMappingRule(
    val javaProperty: String,
    val javaValues: List<String>,
    val bedrockStateKey: String,
    val bedrockStateType: String,
    val bedrockValues: List<String>,
    val molangTemplate: String,
    val componentsByValue: Map<String, String>
)

data class ItemIdMappingRule(
    val javaId: String,
    val bedrockId: String,
    val handEquipped: Boolean,
    val category: String
)

data class MappingSchema(
    val schemaVersion: String,
    val bedrockFormatVersion: String,
    val manifestPath: String,
    val packIconPath: String,
    val terrainTextureAtlas: String,
    val itemTextureAtlas: String,
    val blocksRegistry: String,
    val langIndex: String,
    val langDir: String,
    val pathRules: List<ResourcePathRule>,
    val blockStateMappings: List<BlockStateMappingRule>,
    val itemIdMappings: List<ItemIdMappingRule>,
    val handEquippedParents: Set<String>,
    val rawJson: String
)

data class ConversionOptions(
    val exportFormat: ExportPackageFormat = ExportPackageFormat.MCADDON,
    val targetNamespace: String = "",
    val includeRecipes: Boolean = true,
    val convertLangFiles: Boolean = true,
    val includeKeybindButtons: Boolean = true,
    val upscaleMissingIcon: Boolean = true,
    val selectedKeybindIds: Set<String>? = null,
    val customKeybinds: List<JavaKeybindDefinition> = emptyList()
)

enum class PipelineStageId(val order: Int, val title: String, val subtitle: String) {
    UNPACK_ARCHIVE(1, "Unpacker Arsip .JAR", "Ekstraksi stream ZIP & verifikasi struktur assets/data"),
    EXTRACT_METADATA(2, "Ekstraktor Metadata & AST", "Parsing fabric.mod.json / mods.toml, blockstates, & models"),
    MAP_SCHEMA(3, "Pemetaan Skema JSON", "Translasi Java block states, item IDs, & jalur tekstur"),
    SYNTHESIZE_PACK(4, "Sintesis Bedrock RP & BP", "Pembuatan manifest RP+BP, atlas, blok, item, & tombol aksi"),
    PACKAGE_ARCHIVE(5, "Pengemasan .mcaddon / .mcpack", "Kompresi RP & BP siap impor ke Minecraft Bedrock")
}

enum class StageStatus {
    IDLE, RUNNING, COMPLETED, WARNING
}

data class PipelineStageState(
    val stage: PipelineStageId,
    val status: StageStatus,
    val detail: String
)

data class BedrockOutputFile(
    val relativePath: String,
    val packLayer: String, // "RP" or "BP" or "ROOT"
    val byteCount: Int,
    val textPreview: String?,
    val bytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BedrockOutputFile) return false
        return relativePath == other.relativePath && packLayer == other.packLayer && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = relativePath.hashCode()
        result = 31 * result + packLayer.hashCode()
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

data class ConversionStats(
    val texturesConverted: Int,
    val blockStatesMapped: Int,
    val itemsMapped: Int,
    val recipesPorted: Int,
    val langKeysTranslated: Int,
    val totalOutputFiles: Int,
    val totalOutputBytes: Long,
    val rpFileCount: Int = 0,
    val bpFileCount: Int = 0,
    val actionButtonCount: Int = 0
)

data class ConversionResult(
    val modName: String,
    val namespace: String,
    val exportFormat: ExportPackageFormat,
    val suggestedFileName: String,
    val outputFiles: List<BedrockOutputFile>,
    val convertedTextures: List<JavaTextureAsset>,
    val warnings: List<String>,
    val stats: ConversionStats,
    val generatedAtMillis: Long,
    val actionButtons: List<BedrockActionButtonSpec> = emptyList(),
    val usageGuideSteps: List<String> = emptyList()
)
