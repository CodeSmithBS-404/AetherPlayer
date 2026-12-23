package com.aether.player.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.player.core.model.AudioEqState
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.model.ScreenLockMode
import com.aether.player.core.model.UpscalePreset
import com.aether.player.core.model.VideoEqState
import com.aether.player.core.model.VideoInfoSnapshot
import com.aether.player.core.util.Formatters
import com.aether.player.player.PlayerUiState
import com.aether.player.ui.theme.OledBorder
import com.aether.player.ui.theme.OledSurfaceContainer
import com.aether.player.ui.theme.OledSurfaceHigh

@Composable
fun AudioSuiteSheet(
    state: PlayerUiState,
    onSelectAudio: (Int?) -> Unit,
    onAudioDelayChange: (Long) -> Unit,
    onSaveBtProfile: () -> Unit,
    onUpdateAudioEq: (AudioEqState) -> Unit,
    onBoostVolumeChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Audio & Lip-Sync Suite", style = MaterialTheme.typography.titleLarge)

            Text("Audio Tracks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            CompactOptionRow("Disable Audio", state.audioTracks.none { it.isSelected }) { onSelectAudio(null) }
            state.audioTracks.forEach { track ->
                CompactOptionRow(track.displayLabel, track.isSelected) { onSelectAudio(track.id) }
            }

            HorizontalDivider(color = OledBorder)

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.BluetoothAudio, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(state.activeAudioRoute.deviceName, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
                Text("${if (state.audioDelayMs >= 0) "+" else ""}${state.audioDelayMs} ms", style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.primary))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onAudioDelayChange(state.audioDelayMs - 20L) }) { Text("-20ms") }
                Slider(
                    value = state.audioDelayMs.toFloat(),
                    onValueChange = { onAudioDelayChange((it / 10).toLong() * 10L) },
                    valueRange = -500f..500f,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { onAudioDelayChange(state.audioDelayMs + 20L) }) { Text("+20ms") }
            }
            Button(
                onClick = onSaveBtProfile,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), contentColor = MaterialTheme.colorScheme.primary),
            ) {
                Text("Save Lip-Sync Profile for ${state.activeAudioRoute.deviceName}")
            }

            HorizontalDivider(color = OledBorder)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Software Volume Boost (alimiter)", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
                Text("${state.boostVolumePercent}%", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
            }
            Slider(
                value = state.boostVolumePercent.toFloat(),
                onValueChange = { onBoostVolumeChange(it.toInt()) },
                valueRange = 0f..(if (state.settings.volumeBoostEnabled) 200f else 100f),
            )

            ToggleSettingRow(Icons.Rounded.Nightlight, "Night Mode (Dialogue Boost)", "Dynamic compression keeps speech crisp", state.audioEq.nightMode) {
                onUpdateAudioEq(state.audioEq.copy(nightMode = it))
            }
            ToggleSettingRow(Icons.Rounded.Hearing, "Single-Earbud Mono Downmix", "Merge stereo/surround channels to mono", state.audioEq.monoDownmix) {
                onUpdateAudioEq(state.audioEq.copy(monoDownmix = it))
            }

            HorizontalDivider(color = OledBorder)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("10-Band Equalizer", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
                Switch(checked = state.audioEq.enabled, onCheckedChange = { onUpdateAudioEq(state.audioEq.copy(enabled = it)) })
            }
            if (state.audioEq.enabled) {
                AudioEqState.LABELS.forEachIndexed { idx, label ->
                    val gain = state.audioEq.bandsDb.getOrElse(idx) { 0 }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${label}Hz", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(42.dp))
                        Slider(
                            value = gain.toFloat(),
                            onValueChange = { v ->
                                val next = state.audioEq.bandsDb.toMutableList()
                                next[idx] = v.toInt()
                                onUpdateAudioEq(state.audioEq.copy(bandsDb = next))
                            },
                            valueRange = -12f..12f,
                            modifier = Modifier.weight(1f),
                        )
                        Text("${if (gain >= 0) "+" else ""}${gain}dB", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(38.dp))
                    }
                }
                OutlinedButton(onClick = { onUpdateAudioEq(state.audioEq.copy(bandsDb = List(10) { 0 })) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Reset EQ Flat")
                }
            }
        }
    }
}

@Composable
fun SubtitleSuiteSheet(
    state: PlayerUiState,
    onSelectPrimary: (Int?) -> Unit,
    onSelectSecondary: (Int?) -> Unit,
    onSubDelayChange: (Long) -> Unit,
    onPickExternalSub: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Subtitles (Dual Engine)", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onPickExternalSub) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Load File")
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sync", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp))
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = { onSubDelayChange(state.subDelayMs - 50L) }) { Text("-50ms") }
                Text("${if (state.subDelayMs >= 0) "+" else ""}${state.subDelayMs}ms", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                OutlinedButton(onClick = { onSubDelayChange(state.subDelayMs + 50L) }) { Text("+50ms") }
            }

            HorizontalDivider(color = OledBorder)
            Text("Primary Track (Bottom)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            CompactOptionRow("Off", state.subtitleTracks.none { it.isSelected }) { onSelectPrimary(null) }
            state.subtitleTracks.forEach { track ->
                CompactOptionRow(track.displayLabel, track.isSelected) { onSelectPrimary(track.id) }
            }

            if (state.subtitleTracks.isNotEmpty()) {
                HorizontalDivider(color = OledBorder)
                Text("Secondary Track (Top — Dual Subtitles)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                CompactOptionRow("Off", state.secondarySubTrackId == null) { onSelectSecondary(null) }
                state.subtitleTracks.forEach { track ->
                    CompactOptionRow(track.displayLabel, state.secondarySubTrackId == track.id) { onSelectSecondary(track.id) }
                }
            }
        }
    }
}

@Composable
fun VideoUpscaleSheet(
    state: PlayerUiState,
    onSelectUpscalePreset: (UpscalePreset) -> Unit,
    onToggleDeband: () -> Unit,
    onUpdateVideoEq: (VideoEqState) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Text("GPU Upscale & Video EQ", style = MaterialTheme.typography.titleLarge)
            }

            Text("Super-Resolution Presets (libplacebo + GLSL)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)

            UpscalePreset.entries.forEach { preset ->
                val selected = state.upscalePreset == preset
                val batteryColor = when (preset.batteryTag) {
                    "Low" -> Color(0xFF00E676)
                    "Medium" -> Color(0xFFFFB74D)
                    else -> Color(0xFFFF5252)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else OledSurfaceHigh)
                        .border(0.75.dp, if (selected) MaterialTheme.colorScheme.primary else OledBorder, RoundedCornerShape(12.dp))
                        .clickable { onSelectUpscalePreset(preset) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(preset.label, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, color = if (selected) MaterialTheme.colorScheme.primary else Color.White))
                        Text(preset.subtitle, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp))
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(batteryColor.copy(alpha = 0.16f))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    ) {
                        Text("Battery: ${preset.batteryTag}", style = MaterialTheme.typography.labelSmall.copy(color = batteryColor))
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Debanding Filter", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp))
                    Text("Smooths dark-scene color banding", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp))
                }
                Switch(checked = state.debandEnabled, onCheckedChange = { onToggleDeband() })
            }

            HorizontalDivider(color = OledBorder)
            Text("Real-Time Video Equalizer", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            EqSliderRow("Brightness", state.videoEq.brightness) { onUpdateVideoEq(state.videoEq.copy(brightness = it)) }
            EqSliderRow("Contrast", state.videoEq.contrast) { onUpdateVideoEq(state.videoEq.copy(contrast = it)) }
            EqSliderRow("Saturation", state.videoEq.saturation) { onUpdateVideoEq(state.videoEq.copy(saturation = it)) }
            EqSliderRow("Gamma", state.videoEq.gamma) { onUpdateVideoEq(state.videoEq.copy(gamma = it)) }
            EqSliderRow("Hue", state.videoEq.hue) { onUpdateVideoEq(state.videoEq.copy(hue = it)) }
            OutlinedButton(onClick = { onUpdateVideoEq(VideoEqState()) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reset Video Equalizer")
            }
        }
    }
}

@Composable
fun SpeedSheet(
    currentSpeed: Double,
    onSelectSpeed: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val presets = listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5, 3.0, 4.0)
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Playback Speed", style = MaterialTheme.typography.titleLarge)
            Slider(
                value = currentSpeed.toFloat(),
                onValueChange = { onSelectSpeed(((it * 20).toInt() / 20.0).coerceIn(0.25, 4.0)) },
                valueRange = 0.25f..4.0f,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(presets) { p ->
                    FilterChip(
                        selected = kotlin.math.abs(currentSpeed - p) < 0.02,
                        onClick = { onSelectSpeed(p); onDismiss() },
                        label = { Text("${p}x") },
                    )
                }
            }
        }
    }
}

@Composable
fun VideoInfoSheet(
    info: VideoInfoSnapshot,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.primary)
                Text("Video Properties & Codec Inspector", style = MaterialTheme.typography.titleLarge)
            }
            HorizontalDivider(color = OledBorder)
            InfoRow("Raw Filename", info.rawFilename)
            InfoRow("Container", info.container)
            InfoRow("File Size", info.fileSize)
            HorizontalDivider(color = OledBorder)
            InfoRow("Video Codec", info.videoCodec)
            InfoRow("Pixel Format", info.videoProfile)
            InfoRow("Resolution", info.resolution)
            InfoRow("Frame Rate", info.fps)
            InfoRow("Video Bitrate", info.videoBitrate)
            InfoRow("Color Primaries", info.colorPrimaries)
            InfoRow("Dynamic Range", info.hdrFormat)
            InfoRow("HW Decoder", info.hwdec)
            HorizontalDivider(color = OledBorder)
            InfoRow("Audio Codec", info.audioCodec)
            InfoRow("Channels", info.audioChannels)
            InfoRow("Sample Rate", info.audioSampleRate)
            InfoRow("Audio Bitrate", info.audioBitrate)
            if (info.filePath.isNotBlank()) {
                HorizontalDivider(color = OledBorder)
                InfoRow("Path", info.filePath)
            }
        }
    }
}

@Composable
fun ToolsSheet(
    state: PlayerUiState,
    onSetSpeed: (Double) -> Unit,
    onFrameBack: () -> Unit,
    onFrameForward: () -> Unit,
    onScreenshot: (Boolean) -> Unit,
    onToggleAbLoop: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenInfo: () -> Unit,
    onLockMode: (ScreenLockMode) -> Unit,
    onResetZoom: () -> Unit,
    onDismiss: () -> Unit,
) {
    val speedPresets = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0)
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Playback Tools", style = MaterialTheme.typography.titleLarge)

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(speedPresets) { preset ->
                    FilterChip(selected = kotlin.math.abs(state.speed - preset) < 0.02, onClick = { onSetSpeed(preset) }, label = { Text("${preset}x") })
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onFrameBack, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.SkipPrevious, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Prev Frame")
                }
                OutlinedButton(onClick = onFrameForward, modifier = Modifier.weight(1f)) {
                    Text("Next Frame")
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Rounded.SkipNext, null, modifier = Modifier.size(18.dp))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { onScreenshot(false); onDismiss() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.CameraAlt, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clean Shot")
                }
                OutlinedButton(onClick = { onScreenshot(true); onDismiss() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.CameraAlt, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("With Subs")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onToggleAbLoop, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Loop, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(when { state.abLoop.isActive -> "Clear A-B"; state.abLoop.pointASec != null -> "Set B"; else -> "A-B Loop" })
                }
                OutlinedButton(onClick = onOpenSleepTimer, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Timer, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(when { state.sleepTimerMinutesLeft != null -> "${state.sleepTimerMinutesLeft}m"; state.sleepAtEndOfVideo -> "End"; else -> "Sleep" })
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { onLockMode(ScreenLockMode.KIDS); onDismiss() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.ChildCare, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Kids Lock")
                }
                OutlinedButton(onClick = { onResetZoom(); onDismiss() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.ZoomOutMap, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("100%")
                }
                OutlinedButton(onClick = onOpenInfo, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Info, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Info")
                }
            }
        }
    }
}

@Composable
fun SleepTimerSheet(
    state: PlayerUiState,
    onSelectMinutes: (Int?) -> Unit,
    onToggleEndOfVideo: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Sleep Timer", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            CompactOptionRow("Off", state.sleepTimerMinutesLeft == null && !state.sleepAtEndOfVideo) { onSelectMinutes(null); onDismiss() }
            listOf(15, 30, 45, 60, 90).forEach { mins ->
                CompactOptionRow("$mins minutes", state.sleepTimerMinutesLeft == mins) { onSelectMinutes(mins); onDismiss() }
            }
            CompactOptionRow("End of current video", state.sleepAtEndOfVideo) { onToggleEndOfVideo(); onDismiss() }
        }
    }
}

@Composable
fun ChapterPickerSheet(
    chapters: List<ChapterInfo>,
    onSelectChapter: (ChapterInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text("Chapters", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            LazyColumn {
                items(chapters, key = { it.index }) { chapter ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSelectChapter(chapter) }.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(Formatters.formatDurationSeconds(chapter.startSeconds), style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.primary, fontFeatureSettings = "tnum"), modifier = Modifier.width(64.dp))
                        Text(chapter.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (chapter.isSkipTarget) {
                            Text("SKIP", style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.primary), modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)).padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(126.dp))
        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium.copy(color = Color.White), modifier = Modifier.weight(1f))
    }
}

@Composable
private fun EqSliderRow(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(78.dp))
        Slider(value = value.toFloat(), onValueChange = { onChange(it.toInt()) }, valueRange = -100f..100f, modifier = Modifier.weight(1f))
        Text("$value", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(34.dp))
    }
}

@Composable
private fun ToggleSettingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(OledSurfaceHigh).border(0.5.dp, OledBorder, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp))
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CompactOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, color = if (selected) MaterialTheme.colorScheme.primary else Color.White, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium), modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
    }
}
