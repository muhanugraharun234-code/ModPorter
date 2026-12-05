package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BedrockActionButtonSpec
import com.example.model.ExportBundleTarget
import com.example.model.ExportPackageFormat
import com.example.model.JavaTextureAsset
import com.example.model.KeybindActionCategory
import com.example.model.TextureCategory
import com.example.ui.ModPorterUiState
import com.example.ui.ModPorterViewModel
import com.example.ui.components.AnimatedVoxelBridgeCube
import com.example.ui.components.CreeperOutlinedTextField
import com.example.ui.components.LocalCreeperExplosionController
import com.example.ui.components.MinecraftFloatingParticles
import com.example.ui.components.SteveWardenChaseBanner
import com.example.ui.components.TexturePreviewWindow
import com.example.ui.components.enchantmentGlint
import com.example.ui.components.rgbTableBorder

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortingWorkbenchScreen(
    state: ModPorterUiState,
    onPickJarClick: () -> Unit,
    onLoadSampleClick: () -> Unit,
    onRemoveModClick: () -> Unit,
    onFormatSelected: (ExportPackageFormat) -> Unit,
    onNamespaceChanged: (String) -> Unit,
    onToggleRecipes: (Boolean) -> Unit,
    onToggleLang: (Boolean) -> Unit,
    onToggleKeybindButtons: (Boolean) -> Unit,
    onToggleKeybindSelection: (String) -> Unit,
    onAddQuickKeybind: (String, String, KeybindActionCategory) -> Unit,
    onRunConversion: () -> Unit,
    onSelectTexture: (JavaTextureAsset) -> Unit,
    onFilterTextures: (TextureCategory?) -> Unit,
    onZoomTextures: (Int) -> Unit,
    onExportTargetClick: (ExportBundleTarget) -> Unit,
    onShareTargetClick: (ExportBundleTarget) -> Unit,
    onCopyCommandClick: (String, String) -> Unit,
    rgbLightsEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 0. Scrollable Steve vs Warden Deep Dark chase banner (scrolls naturally away when scrolling down)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(MaterialTheme.shapes.large)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
                    .testTag("steve_warden_chase_banner")
            ) {
                SteveWardenChaseBanner(modifier = Modifier.fillMaxSize())
            }

            // 1. Animated Minecraft Hero Workbench Banner
            HeroWorkbenchBanner(rgbLightsEnabled = rgbLightsEnabled)

            // 2. .JAR File Uploader Card (redesigned stacked/responsive action layout)
            JarUploaderCard(
                hasLoadedMod = state.modArchive != null,
                isBusy = state.isBusy,
                rgbLightsEnabled = rgbLightsEnabled,
                onPickJarClick = onPickJarClick,
                onLoadSampleClick = onLoadSampleClick
            )

            // 3. Detected Mod Info & Stats with Creeper-triggered Hapus Mod button
            AnimatedVisibility(
                visible = state.modArchive != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                state.modArchive?.let { mod ->
                    DetectedModSummaryCard(
                        modName = mod.modName,
                        modId = mod.modId,
                        version = mod.version,
                        loaderName = mod.loaderType.displayName,
                        fileName = mod.fileName,
                        fileSize = ModPorterViewModel.formatBytes(mod.fileSizeBytes),
                        description = mod.description,
                        blockStateCount = mod.blockStates.size,
                        itemCount = mod.itemModels.size,
                        textureCount = mod.textures.size,
                        recipeCount = mod.recipes.size,
                        classCount = mod.detectedClassCount,
                        isSample = mod.isSampleFixture,
                        rgbLightsEnabled = rgbLightsEnabled,
                        onRemoveModClick = onRemoveModClick
                    )
                }
            }

            // 4. Conversion Options Card (clean 2-card format selector + Creeper-aware namespace input)
            PortingOptionsCard(
                state = state,
                rgbLightsEnabled = rgbLightsEnabled,
                onFormatSelected = onFormatSelected,
                onNamespaceChanged = onNamespaceChanged,
                onToggleRecipes = onToggleRecipes,
                onToggleLang = onToggleLang,
                onToggleKeybindButtons = onToggleKeybindButtons,
                onToggleKeybindSelection = onToggleKeybindSelection,
                onAddQuickKeybind = onAddQuickKeybind,
                onRunConversion = onRunConversion
            )

            // 5. Converted Texture Preview Window
            val previewTextures = state.conversionResult?.convertedTextures
                ?: state.modArchive?.textures
                ?: emptyList()
            TexturePreviewWindow(
                textures = previewTextures,
                selectedTexture = state.selectedTexture,
                activeFilter = state.textureFilter,
                zoomLevel = state.textureZoom,
                onSelectTexture = onSelectTexture,
                onFilterChange = onFilterTextures,
                onZoomChange = onZoomTextures,
                rgbLightsEnabled = rgbLightsEnabled
            )

            // 6. Export .mcaddon (RP+BP) & separate RP/BP .mcpack Action Card
            ExportPackageCard(
                state = state,
                rgbLightsEnabled = rgbLightsEnabled,
                onExportTargetClick = onExportTargetClick,
                onShareTargetClick = onShareTargetClick
            )

            // 7. Post-Porting Usage Guide & Java->Bedrock Action Buttons Card
            AnimatedVisibility(
                visible = state.conversionResult != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                state.conversionResult?.let { result ->
                    UsageGuideCard(
                        modName = result.modName,
                        namespace = result.namespace,
                        steps = result.usageGuideSteps,
                        actionButtons = result.actionButtons,
                        rgbLightsEnabled = rgbLightsEnabled,
                        onCopyCommandClick = onCopyCommandClick
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun HeroWorkbenchBanner(rgbLightsEnabled: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(186.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .border(1.5.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.extraLarge)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_workbench_hero_1796436759666),
            contentDescription = "Banner workbench konversi mod Java ke Bedrock",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xF00B0F14),
                            Color(0xC80B0F14),
                            Color(0x660B0F14)
                        )
                    )
                )
        )
        // Floating Minecraft XP orbs & voxel sparks
        MinecraftFloatingParticles(modifier = Modifier.fillMaxSize(), particleCount = 16)

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                    modifier = Modifier.enchantmentGlint(true)
                ) {
                    Text(
                        text = stringResource(R.string.hero_badge),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.hero_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.hero_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Animated bobbing Java-Amber -> Bedrock-Emerald Voxel Cube
            AnimatedVoxelBridgeCube(
                modifier = Modifier.size(84.dp)
            )
        }
    }
}

@Composable
private fun JarUploaderCard(
    hasLoadedMod: Boolean,
    isBusy: Boolean,
    rgbLightsEnabled: Boolean,
    onPickJarClick: () -> Unit,
    onLoadSampleClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("jar_uploader_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.FolderZip,
                            contentDescription = "Ikon pengunggah arsip JAR",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.uploader_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.uploader_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Clean, balanced button layout that never wraps awkwardly on narrow phones
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onPickJarClick,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .enchantmentGlint(!isBusy)
                        .testTag("upload_jar_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (hasLoadedMod) R.string.action_replace_jar else R.string.action_pick_jar
                        ),
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onLoadSampleClick,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("load_sample_jar_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Science,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_load_sample),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetectedModSummaryCard(
    modName: String,
    modId: String,
    version: String,
    loaderName: String,
    fileName: String,
    fileSize: String,
    description: String,
    blockStateCount: Int,
    itemCount: Int,
    textureCount: Int,
    recipeCount: Int,
    classCount: Int,
    isSample: Boolean,
    rgbLightsEnabled: Boolean,
    onRemoveModClick: () -> Unit
) {
    val creeper = LocalCreeperExplosionController.current
    var deleteAnchor by remember { mutableStateOf(Offset.Zero) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = modName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$modId • v$version • $fileName ($fileSize)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isSample) {
                            BadgePill(
                                text = "Contoh .jar",
                                container = MaterialTheme.colorScheme.secondaryContainer,
                                content = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        BadgePill(
                            text = loaderName,
                            container = MaterialTheme.colorScheme.tertiaryContainer,
                            content = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }

                IconButton(
                    onClick = {
                        creeper?.triggerAt(deleteAnchor)
                        onRemoveModClick()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .onGloballyPositioned { deleteAnchor = it.boundsInRoot().center }
                        .testTag("remove_loaded_mod_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Hapus mod yang dimuat",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .rgbTableBorder(enabled = rgbLightsEnabled, cornerRadiusDp = 12f, phaseOffset = 0.1f),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                FlowRow(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatChip("Tekstur", textureCount.toString())
                    StatChip("BlockStates", blockStateCount.toString())
                    StatChip("Item Model", itemCount.toString())
                    StatChip("Resep", recipeCount.toString())
                    StatChip("JVM .class", classCount.toString())
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortingOptionsCard(
    state: ModPorterUiState,
    rgbLightsEnabled: Boolean,
    onFormatSelected: (ExportPackageFormat) -> Unit,
    onNamespaceChanged: (String) -> Unit,
    onToggleRecipes: (Boolean) -> Unit,
    onToggleLang: (Boolean) -> Unit,
    onToggleKeybindButtons: (Boolean) -> Unit,
    onToggleKeybindSelection: (String) -> Unit,
    onAddQuickKeybind: (String, String, KeybindActionCategory) -> Unit,
    onRunConversion: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(R.string.section_options),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Balanced 2-option format selector cards (MCADDON RP+BP default first)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FormatOptionTile(
                    selected = state.options.exportFormat == ExportPackageFormat.MCADDON,
                    title = ".mcaddon",
                    subtitle = "RP + BP Lengkap",
                    icon = Icons.Rounded.Extension,
                    accentColor = MaterialTheme.colorScheme.primary,
                    rgbLightsEnabled = rgbLightsEnabled,
                    onClick = { onFormatSelected(ExportPackageFormat.MCADDON) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("format_mcaddon_chip")
                )
                FormatOptionTile(
                    selected = state.options.exportFormat == ExportPackageFormat.MCPACK,
                    title = ".mcpack",
                    subtitle = "RP & BP Terpisah",
                    icon = Icons.Rounded.Inventory2,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    rgbLightsEnabled = rgbLightsEnabled,
                    onClick = { onFormatSelected(ExportPackageFormat.MCPACK) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("format_mcpack_chip")
                )
            }

            CreeperOutlinedTextField(
                value = state.options.targetNamespace,
                onValueChange = onNamespaceChanged,
                label = { Text(stringResource(R.string.option_target_namespace)) },
                placeholder = { Text("contoh: emerald_forge") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("namespace_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.option_include_recipes),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                )
                Switch(
                    checked = state.options.includeRecipes,
                    onCheckedChange = onToggleRecipes
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.option_include_lang),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                )
                Switch(
                    checked = state.options.convertLangFiles,
                    onCheckedChange = onToggleLang
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.option_include_keybinds),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Hanya sertakan tombol penting yang dipakai mod (mis. [V] / [J]) + menu UI di Bedrock.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.options.includeKeybindButtons,
                    onCheckedChange = onToggleKeybindButtons,
                    modifier = Modifier.testTag("toggle_keybind_buttons")
                )
            }

            AnimatedVisibility(
                visible = state.options.includeKeybindButtons && state.modArchive != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                val activeButtons = state.conversionResult?.actionButtons.orEmpty()
                val activeIds = activeButtons.map { it.id }.toSet()
                val activeLetters = activeButtons.map { it.javaKeyLabel.uppercase() }.toSet()
                val allDetected = state.modArchive?.detectedKeybinds.orEmpty() + state.options.customKeybinds
                val optionalDetected = allDetected
                    .distinctBy { it.id }
                    .filter { it.id !in activeIds }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .rgbTableBorder(enabled = rgbLightsEnabled, cornerRadiusDp = 12f, phaseOffset = 0.35f),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (activeButtons.isEmpty()) {
                                "Belum ada tombol hotbar dipilih untuk mod ini (hanya blok/item langsung aktif)."
                            } else {
                                "Tombol Menu Aktif (${activeButtons.size}) — ketuk x untuk hapus jika tidak perlu:"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (activeButtons.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                activeButtons.forEach { btn ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clickable { onToggleKeybindSelection(btn.id) }
                                            .testTag("active_keybind_chip_${btn.javaKeyLabel.lowercase()}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "[${btn.javaKeyLabel}]",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = btn.title.substringAfter("• ").take(24),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Hapus tombol ${btn.javaKeyLabel}",
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (optionalDetected.isNotEmpty()) {
                            Text(
                                text = "Keybind lain di mod (opsional):",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                optionalDetected.take(6).forEach { keyDef ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clickable { onToggleKeybindSelection(keyDef.id) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = "Tambah tombol ${keyDef.suggestedKey}",
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = "[${keyDef.suggestedKey}] ${keyDef.label.take(20)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val quickPresets = listOf(
                            Triple("V", "Menu Voice Chat", KeybindActionCategory.VOICE_CHAT),
                            Triple("J", "Peta & Waypoint", KeybindActionCategory.MAP_WAYPOINT),
                            Triple("M", "Menu Mod", KeybindActionCategory.MENU_GUI)
                        ).filter { (letter, _, _) -> letter !in activeLetters }

                        if (quickPresets.isNotEmpty()) {
                            Text(
                                text = "Tambah tombol penting manual:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                quickPresets.forEach { (letter, label, category) ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clickable { onAddQuickKeybind(letter, label, category) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = "Tambah tombol $letter",
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = "[$letter] $label",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.modArchive != null) {
                OutlinedButton(
                    onClick = onRunConversion,
                    enabled = !state.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("run_conversion_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.action_convert_now))
                }
            }
        }
    }
}

@Composable
private fun FormatOptionTile(
    selected: Boolean,
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    rgbLightsEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(MaterialTheme.shapes.medium)
            .then(
                if (selected && rgbLightsEnabled) {
                    Modifier.rgbTableBorder(enabled = true, cornerRadiusDp = 14f, phaseOffset = 0.4f)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) accentColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = if (!(selected && rgbLightsEnabled)) {
            BorderStroke(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accentColor else MaterialTheme.colorScheme.outlineVariant
            )
        } else null
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) accentColor else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportPackageCard(
    state: ModPorterUiState,
    rgbLightsEnabled: Boolean,
    onExportTargetClick: (ExportBundleTarget) -> Unit,
    onShareTargetClick: (ExportBundleTarget) -> Unit
) {
    val result = state.conversionResult
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("export_section_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        border = BorderStroke(
            1.5.dp,
            if (result != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (result != null) Icons.Rounded.CheckCircle else Icons.Rounded.Archive,
                    contentDescription = null,
                    tint = if (result != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.section_export),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (result != null) {
                            "${result.namespace}.mcaddon • ${result.stats.totalOutputFiles} file (${ModPorterViewModel.formatBytes(result.stats.totalOutputBytes)})"
                        } else {
                            "Unggah file .jar untuk menghasilkan RP + BP Bedrock yang siap diekspor."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (result != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BadgePill(
                        text = "RP: ${result.stats.rpFileCount} file",
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    BadgePill(
                        text = "BP: ${result.stats.bpFileCount} file",
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    if (result.stats.actionButtonCount > 0) {
                        BadgePill(
                            text = "${result.stats.actionButtonCount} Tombol Kontrol",
                            container = MaterialTheme.colorScheme.tertiaryContainer,
                            content = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            if (result != null && result.warnings.isNotEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = "Peringatan konversi",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = result.warnings.first(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Primary action: Export complete RP + BP bundle (.mcaddon)
            Button(
                onClick = { onExportTargetClick(ExportBundleTarget.UNIFIED_MCADDON) },
                enabled = result != null && !state.isBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .enchantmentGlint(result != null)
                    .testTag("export_mcpack_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.action_export_mcaddon))
            }

            // Always allow downloading RP (.mcpack) and BP (.mcpack) separately too!
            if (result != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onExportTargetClick(ExportBundleTarget.RP_MCPACK) },
                        enabled = !state.isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("export_rp_mcpack_button")
                    ) {
                        Text("Unduh RP (.mcpack)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { onExportTargetClick(ExportBundleTarget.BP_MCPACK) },
                        enabled = !state.isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("export_bp_mcpack_button")
                    ) {
                        Text("Unduh BP (.mcpack)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                OutlinedButton(
                    onClick = {
                        val target = if (state.options.exportFormat == ExportPackageFormat.MCADDON) {
                            ExportBundleTarget.UNIFIED_MCADDON
                        } else {
                            ExportBundleTarget.RP_MCPACK
                        }
                        onShareTargetClick(target)
                    },
                    enabled = !state.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("share_mcpack_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.action_share_pack))
                }
            }
        }
    }
}

@Composable
private fun UsageGuideCard(
    modName: String,
    namespace: String,
    steps: List<String>,
    actionButtons: List<BedrockActionButtonSpec>,
    rgbLightsEnabled: Boolean,
    onCopyCommandClick: (String, String) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("usage_guide_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.MenuBook,
                            contentDescription = "Panduan Pemakaian Addon",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cara Memakai $modName di Bedrock",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Panduan pasang RP + BP serta tombol pengganti keyboard Java.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Step-by-step table inside RGB-lit border
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .rgbTableBorder(enabled = rgbLightsEnabled, cornerRadiusDp = 12f, phaseOffset = 0.25f),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    steps.forEachIndexed { idx, step ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = step,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            if (actionButtons.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TouchApp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Tombol Penting Pengganti Keybind Java",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    actionButtons.forEachIndexed { index, btn ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .rgbTableBorder(
                                    enabled = rgbLightsEnabled,
                                    cornerRadiusDp = 12f,
                                    phaseOffset = index * 0.16f
                                ),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = btn.javaKeyLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = btn.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = btn.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${btn.bedrockItemId} • /scriptevent ${btn.scriptEventId}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onCopyCommandClick(
                                            "Perintah ${btn.title}",
                                            "/give @s ${btn.bedrockItemId} 1"
                                        )
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Salin perintah ${btn.title}",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgePill(text: String, container: Color, content: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = container
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun StatChip(label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
