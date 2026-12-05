package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.BlockStateMappingRule
import com.example.model.ItemIdMappingRule
import com.example.model.MappingSchema
import com.example.model.ResourcePathRule
import com.example.ui.components.CreeperOutlinedTextField
import com.example.ui.components.LocalCreeperExplosionController
import com.example.ui.components.rgbTableBorder
import com.example.ui.theme.JetBrainsMonoFontFamily

private enum class SchemaSubTab(val label: String) {
    BLOCK_STATES("Block States"),
    ITEM_IDS("Item IDs"),
    RESOURCE_PATHS("Struktur RP"),
    RAW_JSON("JSON Editor")
}

@Composable
fun MappingSchemaScreen(
    schema: MappingSchema,
    onAddItemMapping: (javaId: String, bedrockId: String, handEquipped: Boolean, category: String) -> Unit,
    onAddBlockStateMapping: (javaProp: String, bedrockKey: String, type: String, valuesCsv: String) -> Unit,
    onRemoveItemMapping: (javaId: String) -> Unit,
    onRemoveBlockStateMapping: (javaProperty: String) -> Unit,
    onSaveRawJson: (String) -> Unit,
    onCopySchema: () -> Unit,
    onResetDefault: () -> Unit,
    rgbLightsEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    var activeSubTab by remember { mutableStateOf(SchemaSubTab.BLOCK_STATES) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var editableRawJson by remember(schema.rawJson) { mutableStateOf(schema.rawJson) }
    val creeper = LocalCreeperExplosionController.current
    var clearJsonAnchor by remember { mutableStateOf(Offset.Zero) }
    var resetJsonAnchor by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(schema.rawJson) {
        editableRawJson = schema.rawJson
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.schema_title),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Schema v${schema.schemaVersion} • Bedrock Target ${schema.bedrockFormatVersion}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Button(
                            onClick = { showAddDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("add_mapping_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_add_mapping))
                        }
                    }
                    Text(
                        text = stringResource(R.string.schema_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SchemaSubTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeSubTab == tab,
                        onClick = { activeSubTab = tab },
                        label = { Text(tab.label) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }

            if (activeSubTab != SchemaSubTab.RAW_JSON) {
                CreeperOutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = { Text("Cari properti blockstate atau ID item...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            when (activeSubTab) {
                SchemaSubTab.BLOCK_STATES -> {
                    val filtered = schema.blockStateMappings.filter {
                        searchQuery.isBlank() ||
                            it.javaProperty.contains(searchQuery, ignoreCase = true) ||
                            it.bedrockStateKey.contains(searchQuery, ignoreCase = true)
                    }
                    filtered.forEachIndexed { idx, rule ->
                        BlockStateRuleCard(
                            rule = rule,
                            rgbLightsEnabled = rgbLightsEnabled,
                            phaseOffset = (idx % 6) * 0.12f,
                            onDeleteClick = { onRemoveBlockStateMapping(rule.javaProperty) }
                        )
                    }
                }
                SchemaSubTab.ITEM_IDS -> {
                    val filtered = schema.itemIdMappings.filter {
                        searchQuery.isBlank() ||
                            it.javaId.contains(searchQuery, ignoreCase = true) ||
                            it.bedrockId.contains(searchQuery, ignoreCase = true)
                    }
                    filtered.forEachIndexed { idx, rule ->
                        ItemMappingRuleCard(
                            rule = rule,
                            rgbLightsEnabled = rgbLightsEnabled,
                            phaseOffset = (idx % 6) * 0.12f,
                            onDeleteClick = { onRemoveItemMapping(rule.javaId) }
                        )
                    }
                }
                SchemaSubTab.RESOURCE_PATHS -> {
                    ResourceStructureSummaryCard(schema, rgbLightsEnabled)
                    schema.pathRules.forEachIndexed { idx, rule ->
                        ResourcePathRuleCard(rule, rgbLightsEnabled, (idx % 4) * 0.15f)
                    }
                }
                SchemaSubTab.RAW_JSON -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onSaveRawJson(editableRawJson) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("save_schema_json_button")
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Terapkan JSON")
                        }
                        OutlinedButton(
                            onClick = onCopySchema,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("copy_schema_button")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Salin JSON", modifier = Modifier.size(18.dp))
                        }
                        OutlinedButton(
                            onClick = {
                                creeper?.triggerAt(clearJsonAnchor)
                                editableRawJson = ""
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .onGloballyPositioned { clearJsonAnchor = it.boundsInRoot().center }
                                .testTag("clear_schema_json_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Kosongkan JSON", modifier = Modifier.size(18.dp))
                        }
                        OutlinedButton(
                            onClick = {
                                creeper?.triggerAt(resetJsonAnchor)
                                onResetDefault()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .onGloballyPositioned { resetJsonAnchor = it.boundsInRoot().center }
                                .testTag("reset_schema_button")
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset Default", modifier = Modifier.size(18.dp))
                        }
                    }

                    OutlinedTextField(
                        value = editableRawJson,
                        onValueChange = { next ->
                            if (editableRawJson.isNotEmpty() && next.isEmpty()) {
                                creeper?.triggerAt(clearJsonAnchor)
                            }
                            editableRawJson = next
                        },
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(420.dp)
                            .testTag("schema_json_editor")
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (showAddDialog) {
        AddMappingDialog(
            onDismiss = { showAddDialog = false },
            onAddItem = { javaId, bedrockId, handEquipped, cat ->
                onAddItemMapping(javaId, bedrockId, handEquipped, cat)
                showAddDialog = false
            },
            onAddBlockState = { javaProp, bedrockKey, type, values ->
                onAddBlockStateMapping(javaProp, bedrockKey, type, values)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun BlockStateRuleCard(
    rule: BlockStateMappingRule,
    rgbLightsEnabled: Boolean,
    phaseOffset: Float,
    onDeleteClick: () -> Unit
) {
    val creeper = LocalCreeperExplosionController.current
    var deleteAnchor by remember { mutableStateOf(Offset.Zero) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .rgbTableBorder(enabled = rgbLightsEnabled, cornerRadiusDp = 14f, strokeWidthDp = 1.4f, phaseOffset = phaseOffset),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = if (!rgbLightsEnabled) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = rule.javaProperty,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Icon(
                        imageVector = Icons.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = rule.bedrockStateKey,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = rule.bedrockStateType,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            creeper?.triggerAt(deleteAnchor)
                            onDeleteClick()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .onGloballyPositioned { deleteAnchor = it.boundsInRoot().center }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Hapus aturan ${rule.javaProperty}",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            Text(
                text = "Nilai: ${rule.javaValues.joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Text(
                    text = "Molang: ${rule.molangTemplate}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                )
            }
        }
    }
}

@Composable
private fun ItemMappingRuleCard(
    rule: ItemIdMappingRule,
    rgbLightsEnabled: Boolean,
    phaseOffset: Float,
    onDeleteClick: () -> Unit
) {
    val creeper = LocalCreeperExplosionController.current
    var deleteAnchor by remember { mutableStateOf(Offset.Zero) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .rgbTableBorder(enabled = rgbLightsEnabled, cornerRadiusDp = 14f, strokeWidthDp = 1.4f, phaseOffset = phaseOffset),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = if (!rgbLightsEnabled) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = rule.javaId,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = rule.bedrockId,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = if (rule.handEquipped) "${rule.category} • handheld" else rule.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                IconButton(
                    onClick = {
                        creeper?.triggerAt(deleteAnchor)
                        onDeleteClick()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .onGloballyPositioned { deleteAnchor = it.boundsInRoot().center }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Hapus aturan ${rule.javaId}",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun ResourceStructureSummaryCard(schema: MappingSchema, rgbLightsEnabled: Boolean) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .rgbTableBorder(enabled = rgbLightsEnabled, cornerRadiusDp = 14f, phaseOffset = 0.35f),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = if (!rgbLightsEnabled) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Struktur Root Resource Pack Bedrock",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            listOf(
                "Manifest" to schema.manifestPath,
                "Pack Icon" to schema.packIconPath,
                "Terrain Atlas" to schema.terrainTextureAtlas,
                "Item Atlas" to schema.itemTextureAtlas,
                "Blocks Registry" to schema.blocksRegistry,
                "Lang Index" to schema.langIndex
            ).forEach { (k, v) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(k, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(v, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun ResourcePathRuleCard(
    rule: ResourcePathRule,
    rgbLightsEnabled: Boolean,
    phaseOffset: Float
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .rgbTableBorder(enabled = rgbLightsEnabled, cornerRadiusDp = 14f, strokeWidthDp = 1.4f, phaseOffset = phaseOffset),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = if (!rgbLightsEnabled) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Java: ${rule.sourceGlob}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
            Text(
                text = "Bedrock: ${rule.bedrockTarget}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Atlas Target: ${rule.atlas}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AddMappingDialog(
    onDismiss: () -> Unit,
    onAddItem: (String, String, Boolean, String) -> Unit,
    onAddBlockState: (String, String, String, String) -> Unit
) {
    var isItemRule by remember { mutableStateOf(true) }
    var fieldA by remember { mutableStateOf("") }
    var fieldB by remember { mutableStateOf("") }
    var fieldC by remember { mutableStateOf("items") }
    var handEquipped by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah Aturan Pemetaan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isItemRule,
                        onClick = { isItemRule = true },
                        label = { Text("Item ID") }
                    )
                    FilterChip(
                        selected = !isItemRule,
                        onClick = { isItemRule = false },
                        label = { Text("Block State") }
                    )
                }
                if (isItemRule) {
                    CreeperOutlinedTextField(
                        value = fieldA,
                        onValueChange = { fieldA = it },
                        label = { Text("Java Item ID") },
                        placeholder = { Text("modid:ruby_sword") },
                        singleLine = true
                    )
                    CreeperOutlinedTextField(
                        value = fieldB,
                        onValueChange = { fieldB = it },
                        label = { Text("Bedrock Item ID") },
                        placeholder = { Text("modid:ruby_sword") },
                        singleLine = true
                    )
                    CreeperOutlinedTextField(
                        value = fieldC,
                        onValueChange = { fieldC = it },
                        label = { Text("Kategori Menu") },
                        placeholder = { Text("equipment / items") },
                        singleLine = true
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Hand Equipped (Alat/Senjata)", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = handEquipped, onCheckedChange = { handEquipped = it })
                    }
                } else {
                    CreeperOutlinedTextField(
                        value = fieldA,
                        onValueChange = { fieldA = it },
                        label = { Text("Java Property") },
                        placeholder = { Text("open") },
                        singleLine = true
                    )
                    CreeperOutlinedTextField(
                        value = fieldB,
                        onValueChange = { fieldB = it },
                        label = { Text("Bedrock State Key") },
                        placeholder = { Text("{ns}:is_open") },
                        singleLine = true
                    )
                    CreeperOutlinedTextField(
                        value = fieldC,
                        onValueChange = { fieldC = it },
                        label = { Text("Nilai (pisahkan koma)") },
                        placeholder = { Text("false, true") },
                        singleLine = true
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (isItemRule) {
                    onAddItem(fieldA, fieldB, handEquipped, fieldC)
                } else {
                    val type = if (fieldC.contains("true") || fieldC.contains("false")) "boolean" else "enum"
                    onAddBlockState(fieldA, fieldB, type, fieldC)
                }
            }) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
