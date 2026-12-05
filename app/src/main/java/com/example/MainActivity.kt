package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.ModPorterViewModel
import com.example.ui.WorkbenchTab
import com.example.ui.components.ProvideCreeperExplosionHost
import com.example.ui.components.SteveWardenChaseBanner
import com.example.ui.screens.ArchitectureScreen
import com.example.ui.screens.MappingSchemaScreen
import com.example.ui.screens.PortingWorkbenchScreen
import com.example.ui.theme.ModPorterTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ModPorterTheme {
                ModPorterApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModPorterApp(viewModel: ModPorterViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val shakeOffset = remember { Animatable(0f) }
    var rgbLightsEnabled by remember { mutableStateOf(true) }

    val openJarLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.loadJarFromUri(uri)
        }
    }

    val createPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.exportPackToUri(uri)
        }
    }

    LaunchedEffect(state.statusBanner, state.errorBanner) {
        val msg = state.errorBanner ?: state.statusBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanners()
        }
    }

    BackHandler(enabled = state.activeTab != WorkbenchTab.PORTING) {
        viewModel.selectTab(WorkbenchTab.PORTING)
    }

    ProvideCreeperExplosionHost(
        onScreenShake = {
            scope.launch {
                val offsets = listOf(10f, -10f, 7f, -7f, 4f, -3f, 0f)
                offsets.forEach { target ->
                    shakeOffset.animateTo(target, tween(durationMillis = 36))
                }
            }
        }
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = shakeOffset.value
                    translationY = shakeOffset.value * 0.45f
                }
        ) {
            val useNavigationRail = maxWidth >= 680.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    CenterAlignedTopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { rgbLightsEnabled = !rgbLightsEnabled },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("toggle_rgb_lights_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = if (rgbLightsEnabled) "Matikan lampu RGB samping" else "Nyalakan lampu RGB samping",
                                    tint = if (rgbLightsEnabled) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        },
                        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground
                        )
                    )
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 4.dp
                        ) {
                            WorkbenchTab.entries.forEach { tab ->
                                val selected = state.activeTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { TabIcon(tab, selected) },
                                    label = { Text(tabLabel(tab)) },
                                    modifier = Modifier.testTag("tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                },
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    // Top animated Steve vs Warden Deep Dark chase strip
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .testTag("steve_warden_chase_banner")
                    ) {
                        SteveWardenChaseBanner(modifier = Modifier.fillMaxSize())
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

                    Row(modifier = Modifier.weight(1f)) {
                        if (useNavigationRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                WorkbenchTab.entries.forEach { tab ->
                                    val selected = state.activeTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = { TabIcon(tab, selected) },
                                        label = { Text(tabLabel(tab)) },
                                        modifier = Modifier.testTag("tab_${tab.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            when (state.activeTab) {
                                WorkbenchTab.PORTING -> {
                                    PortingWorkbenchScreen(
                                        state = state,
                                        onPickJarClick = {
                                            openJarLauncher.launch(
                                                arrayOf(
                                                    "application/java-archive",
                                                    "application/x-java-archive",
                                                    "application/zip",
                                                    "application/octet-stream",
                                                    "*/*"
                                                )
                                            )
                                        },
                                        onLoadSampleClick = { viewModel.loadSampleFixture() },
                                        onRemoveModClick = { viewModel.removeLoadedMod() },
                                        onFormatSelected = { viewModel.updateExportFormat(it) },
                                        onNamespaceChanged = { viewModel.updateTargetNamespace(it) },
                                        onToggleRecipes = { viewModel.toggleIncludeRecipes(it) },
                                        onToggleLang = { viewModel.toggleConvertLang(it) },
                                        onRunConversion = { viewModel.runConversion() },
                                        onSelectTexture = { viewModel.selectTexture(it) },
                                        onFilterTextures = { viewModel.setTextureFilter(it) },
                                        onZoomTextures = { viewModel.setTextureZoom(it) },
                                        onExportClick = {
                                            val suggested = state.conversionResult?.suggestedFileName
                                                ?: "converted_mod.${state.options.exportFormat.extension}"
                                            createPackLauncher.launch(suggested)
                                        },
                                        onShareClick = {
                                            scope.launch {
                                                val file = viewModel.createShareablePackFile()
                                                if (file != null) {
                                                    val authority = "${context.packageName}.fileprovider"
                                                    val shareUri = FileProvider.getUriForFile(context, authority, file)
                                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                                        type = "application/octet-stream"
                                                        putExtra(Intent.EXTRA_STREAM, shareUri)
                                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                    }
                                                    context.startActivity(
                                                        Intent.createChooser(intent, "Buka atau Bagikan ${file.name}")
                                                    )
                                                }
                                            }
                                        },
                                        onUninstallAppClick = {
                                            scope.launch {
                                                // Wait for Creeper fuse + detonation before launching Android App Info
                                                delay(650L)
                                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                    data = Uri.fromParts("package", context.packageName, null)
                                                }
                                                context.startActivity(intent)
                                            }
                                        },
                                        rgbLightsEnabled = rgbLightsEnabled
                                    )
                                }
                                WorkbenchTab.SCHEMA -> {
                                    MappingSchemaScreen(
                                        schema = state.schema,
                                        onAddItemMapping = viewModel::addCustomItemMapping,
                                        onAddBlockStateMapping = viewModel::addCustomBlockStateMapping,
                                        onRemoveItemMapping = viewModel::removeItemMapping,
                                        onRemoveBlockStateMapping = viewModel::removeBlockStateMapping,
                                        onSaveRawJson = viewModel::saveRawSchemaJson,
                                        onCopySchema = viewModel::copySchemaToClipboard,
                                        onResetDefault = viewModel::resetSchemaToDefault,
                                        rgbLightsEnabled = rgbLightsEnabled
                                    )
                                }
                                WorkbenchTab.ARCHITECTURE -> {
                                    ArchitectureScreen(
                                        stages = state.pipelineStages,
                                        conversionResult = state.conversionResult,
                                        selectedOutputFile = state.selectedOutputFile,
                                        onSelectOutputFile = viewModel::selectOutputFile,
                                        rgbLightsEnabled = rgbLightsEnabled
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
private fun TabIcon(tab: WorkbenchTab, selected: Boolean) {
    val icon = when (tab) {
        WorkbenchTab.PORTING -> if (selected) Icons.Rounded.Construction else Icons.Outlined.Construction
        WorkbenchTab.SCHEMA -> if (selected) Icons.Rounded.Code else Icons.Outlined.Code
        WorkbenchTab.ARCHITECTURE -> if (selected) Icons.Rounded.AccountTree else Icons.Outlined.AccountTree
    }
    Icon(
        imageVector = icon,
        contentDescription = tabLabel(tab),
        modifier = Modifier.size(24.dp)
    )
}

@Composable
private fun tabLabel(tab: WorkbenchTab): String = when (tab) {
    WorkbenchTab.PORTING -> stringResource(R.string.nav_porting)
    WorkbenchTab.SCHEMA -> stringResource(R.string.nav_schema)
    WorkbenchTab.ARCHITECTURE -> stringResource(R.string.nav_architecture)
}
