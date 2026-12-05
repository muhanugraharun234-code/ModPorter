package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.BedrockPackSynthesizer
import com.example.engine.JavaModParser
import com.example.engine.MappingSchemaRepository
import com.example.engine.SampleModGenerator
import com.example.model.BedrockOutputFile
import com.example.model.BlockStateMappingRule
import com.example.model.ConversionOptions
import com.example.model.ConversionResult
import com.example.model.ExportBundleTarget
import com.example.model.ExportPackageFormat
import com.example.model.ItemIdMappingRule
import com.example.model.JavaKeybindDefinition
import com.example.model.JavaModArchive
import com.example.model.JavaTextureAsset
import com.example.model.KeybindActionCategory
import com.example.model.MappingSchema
import com.example.model.PipelineStageId
import com.example.model.PipelineStageState
import com.example.model.StageStatus
import com.example.model.TextureCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File

enum class WorkbenchTab {
    PORTING,
    SCHEMA,
    ARCHITECTURE
}

data class ModPorterUiState(
    val activeTab: WorkbenchTab = WorkbenchTab.PORTING,
    val modArchive: JavaModArchive? = null,
    val options: ConversionOptions = ConversionOptions(),
    val schema: MappingSchema,
    val conversionResult: ConversionResult? = null,
    val pipelineStages: List<PipelineStageState> = defaultPipelineStages(),
    val selectedTexture: JavaTextureAsset? = null,
    val textureFilter: TextureCategory? = null,
    val textureZoom: Int = 4,
    val selectedOutputFile: BedrockOutputFile? = null,
    val pendingExportTarget: ExportBundleTarget = ExportBundleTarget.UNIFIED_MCADDON,
    val isBusy: Boolean = false,
    val statusBanner: String? = null,
    val errorBanner: String? = null
)

private fun defaultPipelineStages(): List<PipelineStageState> = PipelineStageId.entries.map {
    PipelineStageState(stage = it, status = StageStatus.IDLE, detail = it.subtitle)
}

class ModPorterViewModel(application: Application) : AndroidViewModel(application) {

    private val schemaRepository = MappingSchemaRepository(application)
    private val parser = JavaModParser()
    private val synthesizer = BedrockPackSynthesizer()

    private val _uiState = MutableStateFlow(
        ModPorterUiState(schema = schemaRepository.loadSchema())
    )
    val uiState: StateFlow<ModPorterUiState> = _uiState.asStateFlow()

    fun selectTab(tab: WorkbenchTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun clearBanners() {
        _uiState.update { it.copy(statusBanner = null, errorBanner = null) }
    }

    fun loadJarFromUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    errorBanner = null,
                    statusBanner = "Membaca arsip .jar...",
                    pipelineStages = updateStage(defaultPipelineStages(), PipelineStageId.UNPACK_ARCHIVE, StageStatus.RUNNING)
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = getApplication<Application>().contentResolver
                    val (fileName, fileSize) = queryFileMeta(uri)
                    resolver.openInputStream(uri)?.use { stream ->
                        parser.parse(stream, fileName, fileSize, isSampleFixture = false)
                    } ?: error("Tidak dapat membuka aliran file yang dipilih.")
                }
            }
            result.onSuccess { archive ->
                applyParsedArchive(archive)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorBanner = "Gagal mem-parsing file .jar: ${err.localizedMessage ?: "Format arsip tidak valid"}"
                    )
                }
            }
        }
    }

    fun loadSampleFixture() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    errorBanner = null,
                    statusBanner = "Membuat & memindai contoh mod Fabric (.jar)...",
                    pipelineStages = updateStage(defaultPipelineStages(), PipelineStageId.UNPACK_ARCHIVE, StageStatus.RUNNING)
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val jarBytes = SampleModGenerator.buildSampleFabricModJar()
                    ByteArrayInputStream(jarBytes).use { stream ->
                        parser.parse(
                            inputStream = stream,
                            fileName = "emerald-forge-1.4.2.jar",
                            fileSizeBytes = jarBytes.size.toLong(),
                            isSampleFixture = true
                        )
                    }
                }
            }
            result.onSuccess { archive ->
                applyParsedArchive(archive)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, errorBanner = err.localizedMessage)
                }
            }
        }
    }

    private suspend fun applyParsedArchive(archive: JavaModArchive) {
        val updatedOptions = _uiState.value.options.copy(
            targetNamespace = archive.modId,
            selectedKeybindIds = null,
            customKeybinds = emptyList()
        )
        _uiState.update {
            it.copy(
                modArchive = archive,
                options = updatedOptions,
                selectedTexture = archive.textures.firstOrNull { tex -> tex.category != TextureCategory.PACK_ICON }
                    ?: archive.textures.firstOrNull(),
                textureFilter = null
            )
        }
        runConversionInternal(archive, updatedOptions, _uiState.value.schema)
    }

    fun updateExportFormat(format: ExportPackageFormat) {
        val current = _uiState.value
        val newOptions = current.options.copy(exportFormat = format)
        _uiState.update { it.copy(options = newOptions) }
        current.modArchive?.let { archive ->
            viewModelScope.launch { runConversionInternal(archive, newOptions, current.schema) }
        }
    }

    fun updateTargetNamespace(namespace: String) {
        _uiState.update { it.copy(options = it.options.copy(targetNamespace = namespace)) }
    }

    fun toggleIncludeRecipes(enabled: Boolean) {
        val current = _uiState.value
        val newOptions = current.options.copy(includeRecipes = enabled)
        _uiState.update { it.copy(options = newOptions) }
        current.modArchive?.let { archive ->
            viewModelScope.launch { runConversionInternal(archive, newOptions, current.schema) }
        }
    }

    fun toggleConvertLang(enabled: Boolean) {
        val current = _uiState.value
        val newOptions = current.options.copy(convertLangFiles = enabled)
        _uiState.update { it.copy(options = newOptions) }
        current.modArchive?.let { archive ->
            viewModelScope.launch { runConversionInternal(archive, newOptions, current.schema) }
        }
    }

    fun toggleIncludeKeybindButtons(enabled: Boolean) {
        val current = _uiState.value
        val newOptions = current.options.copy(includeKeybindButtons = enabled)
        _uiState.update { it.copy(options = newOptions) }
        current.modArchive?.let { archive ->
            viewModelScope.launch { runConversionInternal(archive, newOptions, current.schema) }
        }
    }

    fun toggleKeybindSelection(keybindId: String) {
        val current = _uiState.value
        val activeIds = current.options.selectedKeybindIds
            ?: current.conversionResult?.actionButtons?.map { it.id }?.toSet()
            ?: current.modArchive?.detectedKeybinds?.filter { it.isEssential }?.map { it.id }?.toSet()
            ?: emptySet()

        val nextIds = if (keybindId in activeIds) activeIds - keybindId else activeIds + keybindId
        val newOptions = current.options.copy(
            includeKeybindButtons = true,
            selectedKeybindIds = nextIds
        )
        _uiState.update { it.copy(options = newOptions) }
        current.modArchive?.let { archive ->
            viewModelScope.launch { runConversionInternal(archive, newOptions, current.schema) }
        }
    }

    fun addQuickKeybindButton(
        letter: String,
        label: String,
        category: KeybindActionCategory
    ) {
        val current = _uiState.value
        val cleanLetter = letter.trim().uppercase().take(1).ifBlank { "V" }
        val modId = current.modArchive?.modId ?: "custom_mod"
        val id = JavaModParser.sanitizeIdentifier("key_${cleanLetter.lowercase()}_${category.name.lowercase()}")
        val existingDetected = current.modArchive?.detectedKeybinds?.firstOrNull { it.id == id }
        val existingCustom = current.options.customKeybinds.firstOrNull { it.id == id }

        val targetId = existingDetected?.id ?: existingCustom?.id ?: id
        val newCustomList = if (existingDetected == null && existingCustom == null) {
            current.options.customKeybinds + JavaKeybindDefinition(
                id = targetId,
                translationKey = "key.$modId.${cleanLetter.lowercase()}",
                label = label,
                suggestedKey = cleanLetter,
                actionCategory = category,
                isEssential = true,
                sourceHint = "Ditambahkan manual"
            )
        } else {
            current.options.customKeybinds
        }

        val baseActiveIds = current.options.selectedKeybindIds
            ?: current.conversionResult?.actionButtons?.map { it.id }?.toSet()
            ?: current.modArchive?.detectedKeybinds?.filter { it.isEssential }?.map { it.id }?.toSet()
            ?: emptySet()

        val newOptions = current.options.copy(
            includeKeybindButtons = true,
            customKeybinds = newCustomList,
            selectedKeybindIds = baseActiveIds + targetId
        )
        _uiState.update { it.copy(options = newOptions) }
        current.modArchive?.let { archive ->
            viewModelScope.launch { runConversionInternal(archive, newOptions, current.schema) }
        }
    }

    fun prepareExportTarget(target: ExportBundleTarget): String {
        _uiState.update { it.copy(pendingExportTarget = target) }
        val res = _uiState.value.conversionResult
        val base = res?.namespace?.ifBlank { "converted_mod" } ?: "converted_mod"
        return "${base}${target.suffix}.${target.extension}"
    }

    fun runConversion() {
        val state = _uiState.value
        val archive = state.modArchive ?: return
        viewModelScope.launch {
            runConversionInternal(archive, state.options, state.schema)
        }
    }

    private suspend fun runConversionInternal(
        archive: JavaModArchive,
        options: ConversionOptions,
        schema: MappingSchema
    ) {
        _uiState.update { it.copy(isBusy = true, errorBanner = null) }
        val result = withContext(Dispatchers.Default) {
            synthesizer.convert(archive, schema, options)
        }
        val stages = listOf(
            PipelineStageState(
                PipelineStageId.UNPACK_ARCHIVE,
                StageStatus.COMPLETED,
                "${archive.totalZipEntries} entri ZIP (${archive.loaderType.displayName}) diekstrak"
            ),
            PipelineStageState(
                PipelineStageId.EXTRACT_METADATA,
                if (archive.detectedClassCount > 0) StageStatus.WARNING else StageStatus.COMPLETED,
                "${archive.blockStates.size} blockstate, ${archive.itemModels.size} model item, ${archive.detectedClassCount} .class"
            ),
            PipelineStageState(
                PipelineStageId.MAP_SCHEMA,
                StageStatus.COMPLETED,
                "Skema v${schema.schemaVersion} -> target Bedrock ${schema.bedrockFormatVersion}"
            ),
            PipelineStageState(
                PipelineStageId.SYNTHESIZE_PACK,
                StageStatus.COMPLETED,
                "${result.stats.texturesConverted} tekstur, ${result.stats.blockStatesMapped} blok, ${result.stats.itemsMapped} item, ${result.stats.recipesPorted} resep"
            ),
            PipelineStageState(
                PipelineStageId.PACKAGE_ARCHIVE,
                StageStatus.COMPLETED,
                "Siap diekspor sebagai ${result.suggestedFileName} (${result.stats.totalOutputFiles} file)"
            )
        )
        val firstSelectedTexture = result.convertedTextures.firstOrNull { it.category != TextureCategory.PACK_ICON }
            ?: result.convertedTextures.firstOrNull()
        val firstTextFile = result.outputFiles.firstOrNull { it.textPreview != null }

        _uiState.update { state ->
            val keepTexture = state.selectedTexture?.let { sel ->
                result.convertedTextures.firstOrNull { it.sourcePath == sel.sourcePath }
            } ?: firstSelectedTexture
            state.copy(
                conversionResult = result,
                pipelineStages = stages,
                selectedTexture = keepTexture,
                selectedOutputFile = firstTextFile,
                isBusy = false,
                statusBanner = "Konversi selesai: ${result.stats.totalOutputFiles} file Bedrock siap diekspor."
            )
        }
    }

    fun selectTexture(texture: JavaTextureAsset) {
        _uiState.update { it.copy(selectedTexture = texture) }
    }

    fun setTextureFilter(category: TextureCategory?) {
        _uiState.update { it.copy(textureFilter = category) }
    }

    fun setTextureZoom(zoom: Int) {
        _uiState.update { it.copy(textureZoom = zoom) }
    }

    fun selectOutputFile(file: BedrockOutputFile) {
        _uiState.update { it.copy(selectedOutputFile = file) }
    }

    fun exportPackToUri(uri: Uri) {
        val state = _uiState.value
        val result = state.conversionResult ?: return
        val target = state.pendingExportTarget
        val fileName = "${result.namespace.ifBlank { "converted_mod" }}${target.suffix}.${target.extension}"
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            val exportRes = withContext(Dispatchers.IO) {
                runCatching {
                    val zipBytes = synthesizer.packageToZipBytes(result, target)
                    val resolver = getApplication<Application>().contentResolver
                    resolver.openOutputStream(uri)?.use { out ->
                        out.write(zipBytes)
                        out.flush()
                    } ?: error("Gagal membuka tujuan penulisan file.")
                    zipBytes.size
                }
            }
            exportRes.onSuccess { byteCount ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusBanner = "Berhasil mengekspor $fileName (${formatBytes(byteCount.toLong())})."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorBanner = "Gagal mengekspor paket: ${err.localizedMessage}"
                    )
                }
            }
        }
    }

    suspend fun createShareablePackFile(
        target: ExportBundleTarget = ExportBundleTarget.UNIFIED_MCADDON
    ): File? = withContext(Dispatchers.IO) {
        val result = _uiState.value.conversionResult ?: return@withContext null
        runCatching {
            val exportDir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
            val fileName = "${result.namespace.ifBlank { "converted_mod" }}${target.suffix}.${target.extension}"
            val targetFile = File(exportDir, fileName)
            val bytes = synthesizer.packageToZipBytes(result, target)
            targetFile.writeBytes(bytes)
            targetFile
        }.getOrNull()
    }

    fun addCustomItemMapping(javaId: String, bedrockId: String, handEquipped: Boolean, category: String) {
        val cleanJava = javaId.trim()
        val cleanBedrock = bedrockId.trim()
        if (cleanJava.isEmpty() || cleanBedrock.isEmpty()) {
            _uiState.update { it.copy(errorBanner = "Java ID dan Bedrock ID tidak boleh kosong.") }
            return
        }
        val currentSchema = _uiState.value.schema
        schemaRepository.addItemMapping(
            currentSchema,
            ItemIdMappingRule(cleanJava, cleanBedrock, handEquipped, category.ifBlank { "items" })
        ).onSuccess { updated ->
            _uiState.update { it.copy(schema = updated, statusBanner = "Aturan item '$cleanJava' disimpan.") }
            _uiState.value.modArchive?.let { archive ->
                viewModelScope.launch { runConversionInternal(archive, _uiState.value.options, updated) }
            }
        }.onFailure { err ->
            _uiState.update { it.copy(errorBanner = "Gagal menyimpan aturan: ${err.localizedMessage}") }
        }
    }

    fun addCustomBlockStateMapping(
        javaProperty: String,
        bedrockStateKey: String,
        stateType: String,
        valuesCsv: String
    ) {
        val prop = javaProperty.trim()
        val key = bedrockStateKey.trim()
        val values = valuesCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (prop.isEmpty() || key.isEmpty() || values.isEmpty()) {
            _uiState.update { it.copy(errorBanner = "Lengkapi properti, state key Bedrock, dan daftar nilai.") }
            return
        }
        val molang = if (stateType == "enum") {
            "q.block_state('$key') == '{val}'"
        } else {
            "q.block_state('$key') == {val}"
        }
        val rule = BlockStateMappingRule(
            javaProperty = prop,
            javaValues = values,
            bedrockStateKey = key,
            bedrockStateType = stateType,
            bedrockValues = values,
            molangTemplate = molang,
            componentsByValue = emptyMap()
        )
        schemaRepository.addBlockStateMapping(_uiState.value.schema, rule)
            .onSuccess { updated ->
                _uiState.update { it.copy(schema = updated, statusBanner = "Pemetaan blockstate '$prop' disimpan.") }
                _uiState.value.modArchive?.let { archive ->
                    viewModelScope.launch { runConversionInternal(archive, _uiState.value.options, updated) }
                }
            }
            .onFailure { err ->
                _uiState.update { it.copy(errorBanner = "Gagal menyimpan blockstate: ${err.localizedMessage}") }
            }
    }

    fun saveRawSchemaJson(rawJson: String) {
        schemaRepository.saveCustomSchema(rawJson)
            .onSuccess { updated ->
                _uiState.update {
                    it.copy(
                        schema = updated,
                        statusBanner = "Skema JSON berhasil divalidasi dan diterapkan.",
                        errorBanner = null
                    )
                }
                _uiState.value.modArchive?.let { archive ->
                    viewModelScope.launch { runConversionInternal(archive, _uiState.value.options, updated) }
                }
            }
            .onFailure { err ->
                _uiState.update {
                    it.copy(errorBanner = "JSON tidak valid: ${err.localizedMessage}")
                }
            }
    }

    fun resetSchemaToDefault() {
        val reset = schemaRepository.resetToDefault()
        _uiState.update {
            it.copy(
                schema = reset,
                statusBanner = "Skema pemetaan dikembalikan ke default."
            )
        }
        _uiState.value.modArchive?.let { archive ->
            viewModelScope.launch { runConversionInternal(archive, _uiState.value.options, reset) }
        }
    }

    fun removeItemMapping(javaId: String) {
        schemaRepository.removeItemMapping(_uiState.value.schema, javaId)
            .onSuccess { updated ->
                _uiState.update { it.copy(schema = updated, statusBanner = "Aturan item '$javaId' dihapus.") }
                _uiState.value.modArchive?.let { archive ->
                    viewModelScope.launch { runConversionInternal(archive, _uiState.value.options, updated) }
                }
            }
            .onFailure { err ->
                _uiState.update { it.copy(errorBanner = "Gagal menghapus aturan: ${err.localizedMessage}") }
            }
    }

    fun removeBlockStateMapping(javaProperty: String) {
        schemaRepository.removeBlockStateMapping(_uiState.value.schema, javaProperty)
            .onSuccess { updated ->
                _uiState.update { it.copy(schema = updated, statusBanner = "Pemetaan '$javaProperty' dihapus.") }
                _uiState.value.modArchive?.let { archive ->
                    viewModelScope.launch { runConversionInternal(archive, _uiState.value.options, updated) }
                }
            }
            .onFailure { err ->
                _uiState.update { it.copy(errorBanner = "Gagal menghapus blockstate: ${err.localizedMessage}") }
            }
    }

    fun removeLoadedMod() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                File(getApplication<Application>().cacheDir, "exports").deleteRecursively()
            }
            _uiState.update {
                it.copy(
                    modArchive = null,
                    conversionResult = null,
                    selectedTexture = null,
                    selectedOutputFile = null,
                    textureFilter = null,
                    options = it.options.copy(
                        targetNamespace = "",
                        selectedKeybindIds = null,
                        customKeybinds = emptyList()
                    ),
                    pipelineStages = defaultPipelineStages(),
                    statusBanner = "Mod .jar dan pratinjau paket telah dihapus!"
                )
            }
        }
    }

    fun copySchemaToClipboard() {
        val clipboard = getApplication<Application>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("ModPorter Mapping Schema", _uiState.value.schema.rawJson))
        _uiState.update { it.copy(statusBanner = "Skema JSON disalin ke clipboard.") }
    }

    fun copyCommandToClipboard(label: String, text: String) {
        val clipboard = getApplication<Application>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        _uiState.update { it.copy(statusBanner = "$label disalin: $text") }
    }

    private fun queryFileMeta(uri: Uri): Pair<String, Long> {
        val resolver = getApplication<Application>().contentResolver
        var name = "uploaded_mod.jar"
        var size = 0L
        resolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }

    private fun updateStage(
        stages: List<PipelineStageState>,
        target: PipelineStageId,
        status: StageStatus
    ): List<PipelineStageState> = stages.map {
        if (it.stage == target) it.copy(status = status) else it
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            return when {
                bytes < 1024 -> "$bytes B"
                bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
                else -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
            }
        }
    }
}
