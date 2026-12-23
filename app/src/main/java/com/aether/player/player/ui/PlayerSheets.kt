package com.aether.player.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Hearing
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
import com.aether.player.core.model.TrackInfo
import com.aether.player.core.model.VideoEqState
import com.aether.player.core.model.VideoQualityMode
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

            // Tracks
            Text("Audio Tracks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            val noneSelected = state.audioTracks.none { it.isSelected }
            CompactOptionRow("Disable Audio", noneSelected) { onSelectAudio(null) }
            state.audioTracks.forEach { track ->
                CompactOptionRow(track.displayLabel, track.isSelected) { onSelectAudio(track.id) }
            }

            HorizontalDivider(color = OledBorder)

            // Active Bluetooth Route Lip-Sync Calibration
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.BluetoothAudio, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    text = "Output: ${state.activeAudioRoute.deviceName}",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${if (state.audioDelayMs >= 0) "+" else ""}${state.audioDelayMs} ms",
                    style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.primary),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                    contentColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                Text("Save Lip-Sync Profile for ${state.activeAudioRoute.deviceName}")
            }

            HorizontalDivider(color = OledBorder)

            // 200% Soft-Clipped Volume Boost
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Software Volume Boost (alimiter)", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
                Text("${state.boostVolumePercent}%", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
            }
            Slider(
                value = state.boostVolumePercent.toFloat(),
                onValueChange = { onBoostVolumeChange(it.toInt()) },
                valueRange = 0f..(if (state.settings.volumeBoostEnabled) 200f else 100f),
            )

            // Night Mode & Mono Downmix
            ToggleSettingRow(
                icon = Icons.Rounded.Nightlight,
                title = "Night Mode (Dialogue Boost)",
                subtitle = "Dynamic compression keeps speech crisp",
                checked = state.audioEq.nightMode,
                onCheckedChange = { onUpdateAudioEq(state.audioEq.copy(nightMode = it)) },
            )
            ToggleSettingRow(
                icon = Icons.Rounded.Hearing,
                title = "Single-Earbud Mono Downmix",
                subtitle = "Merge stereo/surround channels to mono",
                checked = state.audioEq.monoDownmix,
                onCheckedChange = { onUpdateAudioEq(state.audioEq.copy(monoDownmix = it)) },
            )

            HorizontalDivider(color = OledBorder)

            // 10-Band Equalizer
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("10-Band Equalizer", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
                Switch(
                    checked = state.audioEq.enabled,
                    onCheckedChange = { onUpdateAudioEq(state.audioEq.copy(enabled = it)) },
                )
            }
            if (state.audioEq.enabled) {
                AudioEqState.LABELS.forEachIndexed { idx, label ->
                    val gain = state.audioEq.bandsDb.getOrElse(idx) { 0 }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${label}Hz", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(42.dp))
                        Slider(
                            value = gain.toFloat(),
                            onValueChange = { v ->
                                val nextBands = state.audioEq.bandsDb.toMutableList()
                                nextBands[idx] = v.toInt()
                                onUpdateAudioEq(state.audioEq.copy(bandsDb = nextBands))
                            },
                            valueRange = -12f..12f,
                            modifier = Modifier.weight(1f),
                        )
                        Text("${if (gain >= 0) "+" else ""}${gain}dB", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(38.dp))
                    }
                }
                OutlinedButton(
                    onClick = { onUpdateAudioEq(state.audioEq.copy(bandsDb = List(10) { 0 })) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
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

            // Live Sync Nudge
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sync", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp))
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = { onSubDelayChange(state.subDelayMs - 50L) }) { Text("-50ms") }
                Text(
                    "${if (state.subDelayMs >= 0) "+" else ""}${state.subDelayMs}ms",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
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
                    CompactOptionRow(track.displayLabel, state.secondarySubTrackId == track.id) {
                        onSelectSecondary(track.id)
                    }
                }
            }
        }
    }
}

@Composable
fun VideoPipelineSheet(
    state: PlayerUiState,
    onToggleQualityMode: () -> Unit,
    onToggleDeband: () -> Unit,
    onUpdateVideoEq: (VideoEqState) -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Video Pipeline & Equalizer", style = MaterialTheme.typography.titleLarge)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.qualityMode == VideoQualityMode.BATTERY_SAVER,
                    onClick = { if (state.qualityMode != VideoQualityMode.BATTERY_SAVER) onToggleQualityMode() },
                    label = { Text("Battery-Saver (gpu)") },
                )
                FilterChip(
                    selected = state.qualityMode == VideoQualityMode.QUALITY,
                    onClick = { if (state.qualityMode != VideoQualityMode.QUALITY) onToggleQualityMode() },
                    label = { Text("Quality (gpu-next HDR)") },
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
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

            OutlinedButton(
                onClick = { onUpdateVideoEq(VideoEqState()) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reset Video Equalizer")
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
    onLockMode: (ScreenLockMode) -> Unit,
    onResetZoom: () -> Unit,
    onDismiss: () -> Unit,
) {
    val speedPresets = listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 2.5, 3.0, 4.0)
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Smart Playback Tools", style = MaterialTheme.typography.titleLarge)

            // Speed Control
            Text("Playback Speed (${String.format(java.util.Locale.US, "%.2gx", state.speed)})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(speedPresets) { preset ->
                    FilterChip(
                        selected = kotlin.math.abs(state.speed - preset) < 0.02,
                        onClick = { onSetSpeed(preset) },
                        label = { Text("${preset}x") },
                    )
                }
            }

            // Frame-by-Frame Stepping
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

            // Screenshots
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

            // Quick Tools Grid
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onToggleAbLoop, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Loop, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        when {
                            state.abLoop.isActive -> "Clear A-B"
                            state.abLoop.pointASec != null -> "Set B"
                            else -> "A-B Loop"
                        },
                    )
                }
                OutlinedButton(onClick = onOpenSleepTimer, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Timer, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        when {
                            state.sleepTimerMinutesLeft != null -> "${state.sleepTimerMinutesLeft}m"
                            state.sleepAtEndOfVideo -> "End"
                            else -> "Sleep"
                        },
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { onLockMode(ScreenLockMode.STANDARD); onDismiss() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Lock")
                }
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Sleep Timer", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            CompactOptionRow("Off", state.sleepTimerMinutesLeft == null && !state.sleepAtEndOfVideo) {
                onSelectMinutes(null); onDismiss()
            }
            listOf(15, 30, 45, 60, 90).forEach { mins ->
                CompactOptionRow("$mins minutes", state.sleepTimerMinutesLeft == mins) {
                    onSelectMinutes(mins); onDismiss()
                }
            }
            CompactOptionRow("End of current video", state.sleepAtEndOfVideo) {
                onToggleEndOfVideo(); onDismiss()
            }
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "Chapters",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            LazyColumn {
                items(chapters, key = { it.index }) { chapter ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectChapter(chapter) }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = Formatters.formatDurationSeconds(chapter.startSeconds),
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = MaterialTheme.colorScheme.primary,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.width(64.dp),
                        )
                        Text(
                            text = chapter.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (chapter.isSkipTarget) {
                            Text(
                                text = "SKIP",
                                style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EqSliderRow(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(78.dp))
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = -100f..100f,
            modifier = Modifier.weight(1f),
        )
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
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(OledSurfaceHigh)
            .border(0.5.dp, OledBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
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
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 14.sp,
                color = if (selected) MaterialTheme.colorScheme.primary else Color.White,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}
