package com.aether.player.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.aether.player.player.VulkanNeuralEngine
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aether.player.AetherApplication
import com.aether.player.BuildConfig
import com.aether.player.core.crash.CrashLogger
import com.aether.player.core.model.AppSettings
import com.aether.player.core.model.AppThemeMode
import com.aether.player.core.model.AudioOutputMode
import com.aether.player.core.model.BackgroundPlayMode
import com.aether.player.core.model.DefaultOrientation
import com.aether.player.core.model.HwDecMode
import com.aether.player.core.model.OledAccent
import com.aether.player.core.model.UpscalePreset
import com.aether.player.core.model.VideoQualityMode
import com.aether.player.core.update.AppUpdater
import com.aether.player.core.update.UpdateInfo
import com.aether.player.ui.theme.OledBlack
import com.aether.player.ui.theme.OledBorder
import com.aether.player.ui.theme.OledSurface
import com.aether.player.ui.theme.OledSurfaceContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as AetherApplication
    val prefs = app.userPreferences
    val settings by prefs.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()

    var checkingUpdate by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    BackHandler { onBack() }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(-1f) }

    var showCrashDialog by remember { mutableStateOf(false) }
    var lastCrashText by remember { mutableStateOf(CrashLogger.readLastCrash(context)) }

    val shaderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) {
                    val name = runCatching {
                        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }.getOrNull() ?: "custom_shader.glsl"
                    val dir = File(context.filesDir, "shaders").apply { mkdirs() }
                    val dest = File(dir, name.replace(Regex("""[^a-zA-Z0-9._-]"""), "_"))
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(dest).use { out -> input.copyTo(out) }
                    }
                    dest.absolutePath to name
                }
                prefs.setCustomShader(copied.first, copied.second, true)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground)
                }
                Text("Settings", style = MaterialTheme.typography.headlineSmall)
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Spacer(Modifier.height(4.dp)) }

            // Aether Vulkan Neural Engine (VNE v3) Live Telemetry Dashboard
            item {
                val telemetry by VulkanNeuralEngine.telemetry.collectAsState()
                SettingsSection("Vulkan Neural Engine (VNE v3)") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Compute API: ${telemetry.computeApi}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            "Native Bridge: ${telemetry.nativeBridge}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                        )
                        Text(
                            "Upscale: ${telemetry.upscaleLabel} (${telemetry.upscaleMultiplier})  •  Render: ${if (telemetry.frameRenderTimeMs > 0f) String.format(java.util.Locale.US, "%.2f ms", telemetry.frameRenderTimeMs) else "—"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                        )
                        Text(
                            "Deband: ${telemetry.debandStrength}  •  HDR: ${telemetry.hdrToneMapping}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "Smart Prefetch (>85%): ${if (telemetry.prefetchActive) "ACTIVE" else "Standby"}  •  Cache: ${telemetry.cacheHeadroomMb} MiB",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (telemetry.prefetchActive) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // App Updates & Auto-Updater
            item {
                SettingsSection("Updates & Version") {
                    Text(
                        "Installed: v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                    )
                    updateStatus?.let { status ->
                        Text(
                            status,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            softWrap = true,
                        )
                    }
                    if (downloadProgress in 0f..1f) {
                        LinearProgressIndicator(
                            progress = { downloadProgress },
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
                        )
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                checkingUpdate = true
                                updateStatus = "Checking GitHub Releases…"
                                scope.launch {
                                    AppUpdater.checkForUpdate()
                                        .onSuccess { info ->
                                            updateInfo = info
                                            updateStatus = if (info.isUpdateAvailable) {
                                                "New version v${info.versionName} (code ${info.remoteVersionCode}) available!"
                                            } else {
                                                "You are on the latest build."
                                            }
                                        }
                                        .onFailure { e ->
                                            updateStatus = "Update check failed: ${e.message}"
                                        }
                                    checkingUpdate = false
                                }
                            },
                            enabled = !checkingUpdate && downloadProgress < 0f,
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (checkingUpdate) "Checking…" else "Check for Updates", maxLines = 1, softWrap = false)
                        }

                        val readyUpdate = updateInfo
                        if (readyUpdate != null && readyUpdate.isUpdateAvailable) {
                            Button(
                                onClick = {
                                    downloadProgress = 0f
                                    updateStatus = "Downloading AetherPlayer v${readyUpdate.versionName}…"
                                    scope.launch {
                                        AppUpdater.downloadAndInstall(context, readyUpdate.downloadUrl) { p ->
                                            downloadProgress = p
                                        }.onFailure { e ->
                                            updateStatus = "Download failed: ${e.message}"
                                        }
                                        downloadProgress = -1f
                                    }
                                },
                                enabled = downloadProgress < 0f,
                            ) {
                                Text("Install Update", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // Appearance: App Theme Switcher + Accent Color
            item {
                SettingsSection("Appearance & Theme") {
                    Text("App Theme", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AppThemeMode.entries) { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { scope.launch { prefs.setThemeMode(mode) } },
                                label = { Text(mode.label, maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                    Text("Accent Color", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(OledAccent.entries) { accent ->
                            val selected = settings.oledAccent == accent
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (selected) Color(accent.hex).copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerLowest)
                                    .border(1.dp, if (selected) Color(accent.hex) else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50))
                                    .clickable { scope.launch { prefs.setOledAccent(accent) } }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(Color(accent.hex)))
                                Text(accent.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onBackground)
                            }
                        }
                    }
                }
            }

            // Library & Privacy (Watch History)
            item {
                SettingsSection("Library & Privacy") {
                    Text("Clear all saved resume timestamps and Continue Watching history without deleting any media files.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { showClearHistoryDialog = true }) {
                        Icon(Icons.Rounded.Delete, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Watch History")
                    }
                }
            }

            // GPU Resolution Upscaling Engine
            item {
                SettingsSection("GPU Upscaling / Super-Resolution") {
                    SettingsSwitch(
                        "Auto AI Upscale on Start",
                        "Automatically applies resolution-aware GLSL enhancement (FSR/CAS/FSRCNNX) and caches per-video profiles",
                        settings.autoAiUpscale,
                    ) {
                        scope.launch { prefs.setAutoAiUpscale(it) }
                    }
                    Text("Powered by libmpv GLSL shaders with persistent GPU binary cache", style = MaterialTheme.typography.bodyMedium)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        UpscalePreset.entries.forEach { preset ->
                            val selected = settings.upscalePreset == preset
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLowest)
                                    .border(
                                        0.75.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(12.dp),
                                    )
                                    .clickable { scope.launch { prefs.setUpscalePreset(preset) } }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(preset.label, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground, softWrap = true)
                                    Text(preset.subtitle, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp), softWrap = true)
                                }
                                Text(
                                    preset.batteryTag,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = when (preset.batteryTag) {
                                        "Low" -> Color(0xFF00E676)
                                        "Medium" -> Color(0xFFFFB300)
                                        else -> Color(0xFFFF5252)
                                    },
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0x22FFFFFF))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Playback & Decoder Engine
            item {
                SettingsSection("Decoder, Orientation & Pipeline") {
                    Text("Default Orientation", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(DefaultOrientation.entries) { orient ->
                            FilterChip(
                                selected = settings.defaultOrientation == orient,
                                onClick = { scope.launch { prefs.setDefaultOrientation(orient) } },
                                label = { Text(orient.label) },
                            )
                        }
                    }
                    Text("Hardware Decoder Mode", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(HwDecMode.entries) { mode ->
                            FilterChip(
                                selected = settings.hwdecMode == mode,
                                onClick = { scope.launch { prefs.setHwDecMode(mode) } },
                                label = { Text(mode.label) },
                            )
                        }
                    }
                    Text("Rendering Pipeline", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(VideoQualityMode.entries) { mode ->
                            FilterChip(
                                selected = settings.videoQualityMode == mode,
                                onClick = { scope.launch { prefs.setVideoQualityMode(mode) } },
                                label = { Text(mode.label) },
                            )
                        }
                    }
                    SettingsSwitch("Debanding (Dark Scenes)", "Smooths gradient banding in anime/HDR", settings.debandEnabled) {
                        scope.launch { prefs.setDebandEnabled(it) }
                    }
                    SettingsSwitch("Display Refresh-Rate Matching", "Matches panel Hz to 24/25/30/60fps video", settings.autoMatchFrameRate) {
                        scope.launch { prefs.setAutoMatchFrameRate(it) }
                    }
                    SettingsSwitch("Adaptive Auto-Orientation", "Smart Portrait/Landscape using active-frame detection & learning", settings.autoAdaptiveOrientation) {
                        scope.launch { prefs.setAutoAdaptiveOrientation(it) }
                    }
                    SettingsSwitch("Auto-Play Next Episode", "5-second dismissible Up Next card at video end", settings.autoPlayNext) {
                        scope.launch { prefs.setAutoPlayNext(it) }
                    }
                    SettingsSwitch("Intro / Outro Skip Chip", "Auto-detect OP/ED/Intro MKV chapters", settings.autoSkipIntroHint) {
                        scope.launch { prefs.setAutoSkipIntroHint(it) }
                    }
                    SettingsSwitch("Auto-Generate Chapters", "Detect scene breaks for videos >= 5 min without embedded chapters", settings.autoChaptersEnabled) {
                        scope.launch { prefs.setAutoChaptersEnabled(it) }
                    }
                    OutlinedButton(
                        onClick = {
                            val removed = com.aether.player.player.AutoChapterGenerator.clearCache(context)
                            Toast.makeText(context, "Cleared $removed cached auto-chapter file(s)", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Delete, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Auto-Chapter Cache", maxLines = 1, softWrap = false)
                    }
                    SettingsSwitch("Auto-Resume After Screen Unlock", "Resumes seamlessly when unlocking the screen if it was playing", settings.autoResumeAfterUnlock) {
                        scope.launch { prefs.setAutoResumeAfterUnlock(it) }
                    }
                    SettingsSwitch("Ambient Mode (Edge Glow)", "Optional subtle glow behind letterboxed video (off for OLED black)", settings.ambientModeEnabled) {
                        scope.launch { prefs.setAmbientModeEnabled(it) }
                    }
                }
            }

            // Custom GLSL Shader Loader
            item {
                SettingsSection("Custom GLSL Shaders (Anime4K / Sharpen)") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { shaderPicker.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(settings.customShaderName ?: "Load .glsl / .hook Shader", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (settings.customShaderPath != null) {
                            IconButton(onClick = { scope.launch { prefs.setCustomShader(null, null, false) } }) {
                                Icon(Icons.Rounded.Delete, "Clear shader", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (settings.customShaderPath != null) {
                        SettingsSwitch("Enable Custom Shader", "Off by default for max battery life", settings.customShaderEnabled) {
                            scope.launch { prefs.setCustomShaderEnabled(it) }
                        }
                    }
                }
            }

            // Audio & Bluetooth Lip-Sync Profiles
            item {
                SettingsSection("Studio Audio DSP & Bluetooth Lip-Sync") {
                    Text("Studio DSP Preset (Pure Direct default · auto-protected)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(com.aether.player.core.model.AudioDspPreset.entries) { preset ->
                            FilterChip(
                                selected = settings.audioDspPreset == preset,
                                onClick = { scope.launch { prefs.setAudioDspPreset(preset) } },
                                label = { Text(preset.label) },
                            )
                        }
                    }
                    Text(settings.audioDspPreset.subtitle, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp))
                    Text("Render Profile (Auto Watchdog)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("auto" to "Auto (Fastest)", "gpu_copy_fallback" to "Compat (gpu+copy)")) { (id, label) ->
                            FilterChip(
                                selected = settings.renderProfile == id,
                                onClick = { scope.launch { prefs.setRenderProfile(id) } },
                                label = { Text(label) },
                            )
                        }
                    }
                    Text("Audio Output Backend", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AudioOutputMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.audioOutputMode == mode,
                                onClick = { scope.launch { prefs.setAudioOutputMode(mode) } },
                                label = { Text(mode.label, maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                    SettingsSwitch("200% Software Volume Boost", "Soft-clipped with alimiter when > 100%", settings.volumeBoostEnabled) {
                        scope.launch { prefs.setVolumeBoostEnabled(it) }
                    }
                    if (settings.bluetoothProfiles.isNotEmpty()) {
                        HorizontalDivider(color = OledBorder)
                        Text("Saved Device Lip-Sync Profiles", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        settings.bluetoothProfiles.forEach { profile ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Rounded.BluetoothAudio, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text(profile.deviceName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground, softWrap = true, modifier = Modifier.weight(1f))
                                Text("${if (profile.delayMs >= 0) "+" else ""}${profile.delayMs} ms", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                IconButton(onClick = { scope.launch { prefs.deleteBluetoothProfile(profile.deviceKey) } }) {
                                    Icon(Icons.Rounded.Delete, "Delete profile", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Background Play
            item {
                SettingsSection("Zero-Video Background Play") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(BackgroundPlayMode.entries) { mode ->
                            FilterChip(
                                selected = settings.backgroundPlayMode == mode,
                                onClick = { scope.launch { prefs.setBackgroundPlayMode(mode) } },
                                label = { Text(mode.label) },
                            )
                        }
                    }
                    Text("Auto-Stop Paused Service (minutes)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(1, 3, 5, 10, 0)) { mins ->
                            FilterChip(
                                selected = settings.idleStopMinutes == mins,
                                onClick = { scope.launch { prefs.setIdleStopMinutes(mins) } },
                                label = { Text(if (mins == 0) "Off" else "${mins}m") },
                            )
                        }
                    }
                }
            }

            // Gestures
            item {
                SettingsSection("Gestures & Controls") {
                    SettingsSwitch("Enable Touch Gestures", "Brightness, volume boost, scrubbing, pinch-zoom, hold-2x", settings.gesturesEnabled) {
                        scope.launch { prefs.setGesturesEnabled(it) }
                    }
                    Text("Double-Tap Seek Interval", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(5, 10, 15, 30)) { sec ->
                            FilterChip(
                                selected = settings.doubleTapSeekSec == sec,
                                onClick = { scope.launch { prefs.setDoubleTapSeekSec(sec) } },
                                label = { Text("${sec}s") },
                            )
                        }
                    }
                    Text("Long-Press Speed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(1.5, 2.0, 2.5, 3.0)) { sp ->
                            FilterChip(
                                selected = settings.holdSpeed == sp,
                                onClick = { scope.launch { prefs.setHoldSpeed(sp) } },
                                label = { Text("${sp}x") },
                            )
                        }
                    }
                }
            }

            // Subtitles & Network Cache
            item {
                SettingsSection("Subtitles & Charset Repair") {
                    Text("Font Size: ${settings.subFontSize}", style = MaterialTheme.typography.bodyMedium)
                    val fontSizeSliderState = remember { SliderState(settings.subFontSize.toFloat(), trackRange = 24f..80f) }
                    fontSizeSliderState.value = settings.subFontSize.toFloat()
                    Slider(
                        state = fontSizeSliderState,
                        onValueChange = {
                            fontSizeSliderState.value = it
                            scope.launch { prefs.setSubFontSize(it.toInt()) }
                        },
                    )
                    Text("Outline Thickness: ${"%.1f".format(settings.subBorderSize)}", style = MaterialTheme.typography.bodyMedium)
                    val borderSliderState = remember { SliderState(settings.subBorderSize, trackRange = 0f..6f) }
                    borderSliderState.value = settings.subBorderSize
                    Slider(
                        state = borderSliderState,
                        onValueChange = {
                            borderSliderState.value = it
                            scope.launch { prefs.setSubBorderSize(it) }
                        },
                    )
                    Text("Vertical Position: ${settings.subPos}%", style = MaterialTheme.typography.bodyMedium)
                    val posSliderState = remember { SliderState(settings.subPos.toFloat(), trackRange = 50f..100f) }
                    posSliderState.value = settings.subPos.toFloat()
                    Slider(
                        state = posSliderState,
                        onValueChange = {
                            posSliderState.value = it
                            scope.launch { prefs.setSubPos(it.toInt()) }
                        },
                    )
                    Text("Subtitle Encoding", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("auto", "UTF-8", "cp1252", "UTF-16", "Shift-JIS", "ISO-8859-1", "cp1251", "cp1256")) { cs ->
                            FilterChip(
                                selected = settings.subCharset == cs,
                                onClick = { scope.launch { prefs.setSubCharset(cs) } },
                                label = { Text(cs) },
                            )
                        }
                    }
                    HorizontalDivider(color = OledBorder)
                    Text("Online Subtitle Providers", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text("Optional free API keys enable 1-tap in-player online subtitle downloads.", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp))
                    var osKeyInput by remember(settings.openSubtitlesApiKey) { mutableStateOf(settings.openSubtitlesApiKey) }
                    var subDlKeyInput by remember(settings.subDlApiKey) { mutableStateOf(settings.subDlApiKey) }
                    var keyStatus by remember { mutableStateOf<String?>(null) }

                    androidx.compose.material3.OutlinedTextField(
                        value = osKeyInput,
                        onValueChange = { osKeyInput = it },
                        label = { Text("OpenSubtitles API Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedButton(onClick = { scope.launch { prefs.setOpenSubtitlesApiKey(osKeyInput); keyStatus = "OpenSubtitles key saved" } }) { Text("Save", maxLines = 1) }
                        OutlinedButton(onClick = {
                            scope.launch {
                                keyStatus = "Testing OpenSubtitles…"
                                com.aether.player.data.subtitles.OnlineSubtitleService.testOpenSubtitlesKey(osKeyInput)
                                    .onSuccess { keyStatus = it }
                                    .onFailure { keyStatus = "OpenSubtitles test failed: ${it.message}" }
                            }
                        }) { Text("Test Key", maxLines = 1) }
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.opensubtitles.com/en/consumers")))
                            }
                        }) { Text("Get Free", maxLines = 1) }
                    }

                    androidx.compose.material3.OutlinedTextField(
                        value = subDlKeyInput,
                        onValueChange = { subDlKeyInput = it },
                        label = { Text("SubDL API Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedButton(onClick = { scope.launch { prefs.setSubDlApiKey(subDlKeyInput); keyStatus = "SubDL key saved" } }) { Text("Save", maxLines = 1) }
                        OutlinedButton(onClick = {
                            scope.launch {
                                keyStatus = "Testing SubDL…"
                                com.aether.player.data.subtitles.OnlineSubtitleService.testSubDlKey(subDlKeyInput)
                                    .onSuccess { keyStatus = it }
                                    .onFailure { keyStatus = "SubDL test failed: ${it.message}" }
                            }
                        }) { Text("Test Key", maxLines = 1) }
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://subdl.com/panel/api")))
                            }
                        }) { Text("Get Free", maxLines = 1) }
                    }
                    keyStatus?.let { status ->
                        Text(status, style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.primary))
                    }
                }
            }

            item {
                SettingsSection("Network RAM Read-Ahead Cache") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(32, 64, 128, 256)) { mb ->
                            FilterChip(
                                selected = settings.networkCacheMb == mb,
                                onClick = { scope.launch { prefs.setNetworkCacheMb(mb) } },
                                label = { Text("${mb} MB") },
                            )
                        }
                    }
                }
            }

            // Diagnostics / Crash Logs
            item {
                SettingsSection("Diagnostics & Crash Logs") {
                    val hasCrash = !lastCrashText.isNullOrBlank()
                    Text(
                        if (hasCrash) "A crash report was captured. Tap to inspect or copy."
                        else "No crashes recorded — everything is clean.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                lastCrashText = CrashLogger.readLastCrash(context)
                                showCrashDialog = true
                            },
                        ) {
                            Icon(Icons.Rounded.BugReport, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("View Crash Log", maxLines = 1)
                        }
                        if (hasCrash) {
                            TextButton(
                                onClick = {
                                    CrashLogger.clear(context)
                                    lastCrashText = null
                                    Toast.makeText(context, "Crash log cleared", Toast.LENGTH_SHORT).show()
                                },
                            ) {
                                Text("Clear", maxLines = 1)
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(28.dp)) }
        }
    }

    if (showCrashDialog) {
        AlertDialog(
            onDismissRequest = { showCrashDialog = false },
            containerColor = OledSurfaceContainer,
            title = { Text("Last Crash Report") },
            text = {
                val content = lastCrashText
                if (content.isNullOrBlank()) {
                    Text("No crash log found in app storage.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(OledBlack)
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = content,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            color = Color(0xFFFFB4AB),
                        )
                    }
                }
            },
            confirmButton = {
                if (!lastCrashText.isNullOrBlank()) {
                    Button(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("AetherPlayer Crash Report", lastCrashText))
                            Toast.makeText(context, "Crash report copied", Toast.LENGTH_SHORT).show()
                        },
                    ) {
                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Report")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showCrashDialog = false }) { Text("Close") }
            },
        )
    }
    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Clear Watch History?") },
            text = {
                Text(
                    "All saved resume timestamps and Continue Watching entries will be cleared. Your video and music files will NOT be deleted.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearHistoryDialog = false
                        scope.launch {
                            app.videoRepository.clearAllWatchHistory()
                            Toast.makeText(context, "Watch history cleared", Toast.LENGTH_SHORT).show()
                        }
                    },
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), softWrap = true)
        content()
    }
}

@Composable
private fun SettingsSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onBackground, fontSize = 13.5.sp), softWrap = true)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp), softWrap = true)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
