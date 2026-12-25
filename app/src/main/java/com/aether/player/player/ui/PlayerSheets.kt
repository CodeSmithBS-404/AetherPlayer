package com.aether.player.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aether.player.core.model.OnlineSubtitleResult
import com.aether.player.data.subtitles.OnlineSubtitleService
import com.aether.player.core.model.AudioDspPreset
import com.aether.player.core.model.AudioEqState
import com.aether.player.core.model.BookmarkItem
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.model.ScreenLockMode
import com.aether.player.core.model.SubtitleFont
import com.aether.player.core.model.UpscalePreset
import com.aether.player.core.model.UpscaleStrength
import com.aether.player.core.model.VideoEqState
import com.aether.player.core.model.VideoInfoSnapshot
import com.aether.player.core.model.VideoItem
import com.aether.player.core.util.Formatters
import com.aether.player.player.AudioQueueManager
import com.aether.player.player.PlayerUiState
import com.aether.player.ui.theme.OledBorder
import com.aether.player.ui.theme.OledSurfaceContainer
import com.aether.player.ui.theme.OledSurfaceHigh

@Composable
fun AudioSuiteSheet(
    state: PlayerUiState,
    onSelectAudio: (Int?) -> Unit,
    onSelectDspPreset: (AudioDspPreset) -> Unit,
    onAudioDelayChange: (Long) -> Unit,
    onSaveBtProfile: () -> Unit,
    onUpdateAudioEq: (AudioEqState) -> Unit,
    onSaveCustomEq: (String) -> Unit,
    onBoostVolumeChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var presetName by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Studio Audio & DSP Suite", style = MaterialTheme.typography.titleLarge)

            Text("Audio Tracks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            CompactOptionRow("Disable Audio", state.audioTracks.none { it.isSelected }) { onSelectAudio(null) }
            state.audioTracks.forEach { track ->
                CompactOptionRow(track.displayLabel, track.isSelected) { onSelectAudio(track.id) }
            }

            HorizontalDivider(color = OledBorder)
            Text("Studio DSP Presets (SoX 20-bit + Brickwall Limiter)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AudioDspPreset.entries) { preset ->
                    FilterChip(
                        selected = state.audioEq.dspPreset == preset,
                        onClick = { onSelectDspPreset(preset) },
                        label = { Text(preset.label) },
                    )
                }
            }
            Text(state.audioEq.dspPreset.subtitle, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp))

            // Center Dialogue Boost (+0 / +3 / +6 dB)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Dialogue Boost", style = MaterialTheme.typography.bodyMedium.copy(color = Color.White), modifier = Modifier.weight(1f))
                listOf(0, 3, 6).forEach { db ->
                    FilterChip(
                        selected = state.audioEq.dialogueBoostDb == db,
                        onClick = { onUpdateAudioEq(state.audioEq.copy(dialogueBoostDb = db)) },
                        label = { Text(if (db == 0) "Off" else "+${db}dB") },
                    )
                }
            }

            // Bass Boost & Soundstage Width
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Bass Boost", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(86.dp))
                Slider(
                    value = state.audioEq.bassBoost.toFloat(),
                    onValueChange = { onUpdateAudioEq(state.audioEq.copy(bassBoost = it.toInt())) },
                    valueRange = 0f..10f,
                    modifier = Modifier.weight(1f),
                )
                Text("${state.audioEq.bassBoost}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(24.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Soundstage", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(86.dp))
                Slider(
                    value = state.audioEq.soundstageWidth.toFloat(),
                    onValueChange = { onUpdateAudioEq(state.audioEq.copy(soundstageWidth = it.toInt())) },
                    valueRange = 0f..10f,
                    modifier = Modifier.weight(1f),
                )
                Text("${state.audioEq.soundstageWidth}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(24.dp))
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
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f), contentColor = MaterialTheme.colorScheme.primary),
            ) {
                Text("Save Lip-Sync Profile for ${state.activeAudioRoute.deviceName}")
            }

            HorizontalDivider(color = OledBorder)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Soft-Clipped Volume Boost (alimiter)", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
                Text("${state.boostVolumePercent}%", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
            }
            Slider(
                value = state.boostVolumePercent.toFloat(),
                onValueChange = { onBoostVolumeChange(it.toInt()) },
                valueRange = 0f..(if (state.settings.volumeBoostEnabled) 200f else 100f),
            )

            ToggleSettingRow(Icons.Rounded.Nightlight, "Night Mode (Dynamic Leveler)", "Quiet speech stays clear, explosions tame", state.audioEq.nightMode) {
                onUpdateAudioEq(state.audioEq.copy(nightMode = it))
            }
            ToggleSettingRow(Icons.Rounded.Hearing, "Single-Earbud Mono Downmix", "Merge stereo/surround channels to mono", state.audioEq.monoDownmix) {
                onUpdateAudioEq(state.audioEq.copy(monoDownmix = it))
            }

            HorizontalDivider(color = OledBorder)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("5-Band Equalizer (Zero-Click lavfi)", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
                Switch(checked = state.audioEq.enabled, onCheckedChange = { onUpdateAudioEq(state.audioEq.copy(enabled = it)) })
            }
            if (state.audioEq.enabled) {
                // Smooth EQ curve preview
                EqCurvePreview(bandsDb = state.audioEq.fiveBandDb, modifier = Modifier.fillMaxWidth().height(56.dp))

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(com.aether.player.core.model.AudioEqPreset.entries) { preset ->
                        FilterChip(
                            selected = state.audioEq.eqPreset == preset,
                            onClick = {
                                if (preset == com.aether.player.core.model.AudioEqPreset.CUSTOM) {
                                    onUpdateAudioEq(state.audioEq.copy(eqPreset = preset))
                                } else {
                                    onUpdateAudioEq(
                                        state.audioEq.copy(
                                            eqPreset = preset,
                                            fiveBandDb = preset.bandsDb,
                                            nightMode = preset.nightMode || state.audioEq.nightMode,
                                        ),
                                    )
                                }
                            },
                            label = { Text(preset.label) },
                        )
                    }
                }

                // Preamp slider (-12..+12 dB)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Preamp", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(46.dp))
                    Slider(
                        value = state.audioEq.preampDb.toFloat(),
                        onValueChange = { v -> onUpdateAudioEq(state.audioEq.copy(preampDb = v.toInt())) },
                        valueRange = -12f..12f,
                        modifier = Modifier.weight(1f),
                    )
                    Text("${if (state.audioEq.preampDb >= 0) "+" else ""}${state.audioEq.preampDb}dB", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(40.dp))
                }

                // 5-band parametric EQ sliders (60Hz, 230Hz, 910Hz, 3.6k, 14k)
                AudioEqState.FIVE_BAND_LABELS.forEachIndexed { idx, label ->
                    val gain = state.audioEq.fiveBandDb.getOrElse(idx) { 0 }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(46.dp))
                        Slider(
                            value = gain.toFloat(),
                            onValueChange = { v ->
                                val next = state.audioEq.fiveBandDb.toMutableList()
                                while (next.size < 5) next.add(0)
                                next[idx] = v.toInt()
                                onUpdateAudioEq(
                                    state.audioEq.copy(
                                        eqPreset = com.aether.player.core.model.AudioEqPreset.CUSTOM,
                                        fiveBandDb = next,
                                    ),
                                )
                            },
                            valueRange = -12f..12f,
                            modifier = Modifier.weight(1f),
                        )
                        Text("${if (gain >= 0) "+" else ""}${gain}dB", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(40.dp))
                    }
                }
                OutlinedButton(
                    onClick = {
                        onUpdateAudioEq(
                            state.audioEq.copy(
                                eqPreset = com.aether.player.core.model.AudioEqPreset.FLAT,
                                fiveBandDb = List(5) { 0 },
                                preampDb = 0,
                                nightMode = false,
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Reset EQ Flat")
                }
            }
        }
    }
}

@Composable
private fun EqCurvePreview(bandsDb: List<Int>, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0A0E16))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        val midY = size.height / 2f
        drawLine(Color(0x28FFFFFF), Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.dp.toPx())
        if (bandsDb.size < 2) return@Canvas
        val path = Path()
        val stepX = size.width / (bandsDb.size - 1).toFloat()
        bandsDb.forEachIndexed { idx, db ->
            val x = idx * stepX
            val y = midY - (db / 12f) * (midY * 0.85f)
            if (idx == 0) path.moveTo(x, y)
            else {
                val prevX = (idx - 1) * stepX
                val prevY = midY - (bandsDb[idx - 1] / 12f) * (midY * 0.85f)
                val cx = (prevX + x) / 2f
                path.cubicTo(cx, prevY, cx, y, x, y)
            }
        }
        drawPath(path, accent, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun SubtitleSuiteSheet(
    state: PlayerUiState,
    onSelectPrimary: (Int?) -> Unit,
    onSelectSecondary: (Int?) -> Unit,
    onLoadDiscoveredSub: (String) -> Unit,
    onSubDelayChange: (Long) -> Unit,
    onPickExternalSub: () -> Unit,
    onUpdateStyle: (Int, Int, Float, String, Boolean) -> Unit,
    onSelectSubFont: (String) -> Unit = {},
    onToggleSubAssOverride: (Boolean) -> Unit = {},
    onSetPreferredLang: (String) -> Unit,
    onSearchOnline: (String, String, String, String) -> Unit,
    onDownloadOnline: (OnlineSubtitleResult) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var activeTab by remember { mutableIntStateOf(0) }
    var query by remember(state.onlineSubQuery) { mutableStateOf(state.onlineSubQuery) }
    var season by remember(state.onlineSubSeason) { mutableStateOf(state.onlineSubSeason) }
    var episode by remember(state.onlineSubEpisode) { mutableStateOf(state.onlineSubEpisode) }
    var selectedLang by remember(state.settings.preferredSubLanguage) { mutableStateOf(state.settings.preferredSubLanguage) }

    val colorPresets = listOf(
        "#FFFFFFFF" to "White",
        "#FFFFEB3B" to "Yellow",
        "#FF22D3EE" to "Cyan",
        "#FF10B981" to "Green",
    )

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Subtitles Hub", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onPickExternalSub) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Load File")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = activeTab == 0, onClick = { activeTab = 0 }, label = { Text("Tracks") })
                FilterChip(selected = activeTab == 1, onClick = { activeTab = 1 }, label = { Text("Device") })
                FilterChip(selected = activeTab == 2, onClick = { activeTab = 2 }, label = { Text("Online") })
            }

            if (activeTab == 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Sync", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp))
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = { onSubDelayChange(state.subDelayMs - 50L) }) { Text("-50ms") }
                    Text(
                        "${if (state.subDelayMs >= 0) "+" else ""}${state.subDelayMs}ms",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    )
                    OutlinedButton(onClick = { onSubDelayChange(state.subDelayMs + 50L) }) { Text("+50ms") }
                    if (state.subDelayMs != 0L) {
                        OutlinedButton(onClick = { onSubDelayChange(0L) }) { Text("0") }
                    }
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

                HorizontalDivider(color = OledBorder)
                Text("Subtitle Style", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                val s = state.settings
                Text("Size: ${s.subFontSize}", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = s.subFontSize.toFloat(),
                    onValueChange = { onUpdateStyle(it.toInt(), s.subPos, s.subBorderSize, s.subFontColorHex, s.subBackgroundEnabled) },
                    valueRange = 24f..80f,
                )
                Text("Vertical Position: ${s.subPos}%", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = s.subPos.toFloat(),
                    onValueChange = { onUpdateStyle(s.subFontSize, it.toInt(), s.subBorderSize, s.subFontColorHex, s.subBackgroundEnabled) },
                    valueRange = 50f..100f,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(colorPresets) { (hex, label) ->
                        FilterChip(
                            selected = s.subFontColorHex.equals(hex, ignoreCase = true),
                            onClick = { onUpdateStyle(s.subFontSize, s.subPos, s.subBorderSize, hex, s.subBackgroundEnabled) },
                            label = { Text(label) },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Translucent Background Box", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(
                        checked = s.subBackgroundEnabled,
                        onCheckedChange = { onUpdateStyle(s.subFontSize, s.subPos, s.subBorderSize, s.subFontColorHex, it) },
                    )
                }

                HorizontalDivider(color = OledBorder)
                Text("Subtitle Font", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SubtitleFont.entries) { font ->
                        FilterChip(
                            selected = s.subFontName.equals(font.mpvFontName, ignoreCase = true),
                            onClick = { onSelectSubFont(font.mpvFontName) },
                            label = { Text(font.label, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Override Inbuilt (.ASS) Font", style = MaterialTheme.typography.bodyMedium.copy(color = Color.White))
                        Text("Apply selected font to embedded styled subtitles", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = s.subAssOverride,
                        onCheckedChange = onToggleSubAssOverride,
                    )
                }
            } else if (activeTab == 1) {
                // --- DEVICE TAB (Auto-discovered local subtitles + SAF picker) ---
                Button(
                    onClick = onPickExternalSub,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Browse Device Storage (.srt/.ass/.ssa/.vtt/.sub)")
                }
                Text(
                    "Selected files are copied safely into app storage and auto-loaded next time this video opens.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(color = OledBorder)
                Text("Auto-Discovered Local Subtitles", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                if (state.discoveredSubtitles.isEmpty()) {
                    Text(
                        "No local subtitle files found in the video folder, Subs/, Subtitles/, or Download/. Tap Browse Device Storage above to pick any file.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    state.discoveredSubtitles.forEach { sub ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(OledSurfaceHigh)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Subtitles, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sub.displayName, style = MaterialTheme.typography.bodyMedium.copy(color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(sub.sourceLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(onClick = { onLoadDiscoveredSub(sub.filePath) }) {
                                Text("Load", fontSize = 12.sp)
                            }
                        }
                    }
                }
            } else {
                // --- DOWNLOAD ONLINE TAB ---
                if (state.onlineSubHash.isNotBlank()) {
                    Text(
                        "Exact timing hash ready: ${state.onlineSubHash.take(12)}…",
                        style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFF10B981)),
                    )
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Movie or Series Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = season,
                        onValueChange = { season = it.filter(Char::isDigit) },
                        label = { Text("Season") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = episode,
                        onValueChange = { episode = it.filter(Char::isDigit) },
                        label = { Text("Episode") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(OnlineSubtitleService.supportedLanguages) { (code, name) ->
                        FilterChip(
                            selected = selectedLang == code,
                            onClick = { selectedLang = code; onSetPreferredLang(code) },
                            label = { Text(name) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onSearchOnline(query, season, episode, selectedLang) },
                        enabled = !state.onlineSubSearching && query.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (state.onlineSubSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.Black)
                        } else {
                            Text("Search Online")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val q = Uri.encode(query.trim())
                            val url = "https://www.opensubtitles.com/en/search-all/q-$q"
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        },
                    ) {
                        Text("Browser")
                    }
                }
                Text(
                    "Configure free OpenSubtitles or SubDL API keys in Settings → Subtitles, or tap Browser and import with Load File.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                state.onlineSubError?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodyMedium.copy(color = Color(0xFFFFB74D), fontSize = 12.sp))
                }
                if (state.onlineSubResults.isNotEmpty()) {
                    HorizontalDivider(color = OledBorder)
                    state.onlineSubResults.forEach { item ->
                        val downloading = state.onlineSubDownloadingId == item.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(OledSurfaceHigh)
                                .clickable(enabled = !downloading) { onDownloadOnline(item) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.bodyMedium.copy(color = Color.White), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val meta = buildString {
                                    append(item.provider).append(" · ").append(item.language)
                                    if (item.isHashMatch) append(" · HASH MATCH")
                                    if (item.downloadCount > 0) append(" · ${item.downloadCount} dl")
                                }
                                Text(meta, style = MaterialTheme.typography.labelSmall.copy(color = if (item.isHashMatch) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant))
                            }
                            Spacer(Modifier.width(8.dp))
                            if (downloading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Get", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VideoUpscaleSheet(
    state: PlayerUiState,
    onSelectUpscalePreset: (UpscalePreset) -> Unit,
    onSelectUpscaleStrength: (UpscaleStrength) -> Unit = {},
    onToggleCompareBypass: () -> Unit,
    onSetCompareBypass: (Boolean) -> Unit = {},
    onToggleDeband: () -> Unit,
    onUpdateVideoEq: (VideoEqState) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Text("AI Upscale & Video EQ", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (state.isCompareBypassActive) Color(0xFFF59E0B).copy(alpha = 0.22f) else OledSurfaceHigh)
                        .border(1.dp, if (state.isCompareBypassActive) Color(0xFFF59E0B) else MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), RoundedCornerShape(50))
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                onSetCompareBypass(true)
                                waitForUpOrCancellation()
                                onSetCompareBypass(false)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        Icons.Rounded.Compare,
                        null,
                        tint = if (state.isCompareBypassActive) Color(0xFFF59E0B) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        if (state.isCompareBypassActive) "Original" else "Hold to Compare",
                        color = if (state.isCompareBypassActive) Color(0xFFF59E0B) else Color.White,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            if (state.upscalePreset == UpscalePreset.AI_AUTO) {
                Text(
                    "Smart Governor active → ${state.effectiveUpscalePreset.label}",
                    style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.primary),
                )
            }

            // Sharpness / Upscale Strength selector (Balanced / Sharp / Ultra)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Upscale Strength",
                    style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.primary),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    UpscaleStrength.entries.forEach { strength ->
                        val selected = state.upscaleStrength == strength
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectUpscaleStrength(strength) },
                            label = {
                                Text(
                                    strength.label,
                                    maxLines = 1,
                                    softWrap = false,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            UpscalePreset.entries.forEach { preset ->
                val selected = state.upscalePreset == preset
                val batteryColor = when (preset.batteryTag) {
                    "Lowest", "Low", "Auto" -> Color(0xFF10B981)
                    "Medium" -> Color(0xFFF59E0B)
                    else -> Color(0xFFF43F5E)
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
                        Text(preset.batteryTag, style = MaterialTheme.typography.labelSmall.copy(color = batteryColor))
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Debanding Filter", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp))
                    Text("Smooths dark-scene WEBRip color banding", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp))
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
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Playback Speed", style = MaterialTheme.typography.titleLarge)
            Slider(
                value = currentSpeed.toFloat(),
                onValueChange = { onSelectSpeed(((it * 20).toInt() / 20.0).coerceIn(0.25, 4.0)) },
                valueRange = 0.25f..4.0f,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(presets) { p ->
                    FilterChip(selected = kotlin.math.abs(currentSpeed - p) < 0.02, onClick = { onSelectSpeed(p); onDismiss() }, label = { Text("${p}x") })
                }
            }
        }
    }
}

@Composable
fun VideoQueueSheet(
    currentMediaKey: String,
    onPlayVideo: (VideoItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val queue by AudioQueueManager.videoQueue.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Up Next Queue (${queue.size})", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
            if (queue.isEmpty()) {
                Text("No items in queue.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(queue, key = { idx, v -> "${idx}_${v.mediaKey}" }, contentType = { _, _ -> "queue_video" }) { idx, item ->
                        val isCurrent = item.mediaKey == currentMediaKey
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else OledSurfaceHigh)
                                .clickable { onPlayVideo(item); onDismiss() }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.cleanTitle.ifBlank { item.title }, style = MaterialTheme.typography.bodyMedium.copy(color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.White, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.formattedDuration, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { AudioQueueManager.moveVideoQueueItem(idx, idx - 1) }, enabled = idx > 0, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.ArrowUpward, "Up", modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { AudioQueueManager.moveVideoQueueItem(idx, idx + 1) }, enabled = idx < queue.lastIndex, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.ArrowDownward, "Down", modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { AudioQueueManager.removeVideoQueueItem(idx) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.Close, "Remove", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VideoInfoSheet(info: VideoInfoSnapshot, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.primary)
                Text("Codec & Thermal Inspector", style = MaterialTheme.typography.titleLarge)
            }
            if (info.isThermalHot) {
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0x33F43F5E)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Warning, null, tint = Color(0xFFF43F5E), modifier = Modifier.size(18.dp))
                    Text("Battery is warm (${info.batteryTempC}). Consider lowering AI Upscale tier.", style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFFFFB4AB)))
                }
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
            InfoRow("Dropped Frames", "VO: ${info.droppedFrames} · Dec: ${info.decoderDroppedFrames}")
            InfoRow("Battery Temp", info.batteryTempC)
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
    onAddBookmark: () -> Unit,
    onFrameBack: () -> Unit,
    onFrameForward: () -> Unit,
    onScreenshot: (Boolean) -> Unit,
    onToggleAbLoop: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenInfo: () -> Unit,
    onLockMode: (ScreenLockMode) -> Unit,
    onResetZoom: () -> Unit,
    onJumpToChapter: (ChapterInfo) -> Unit = {},
    onGenerateSmartChapters: () -> Unit = {},
    onSplitIntervalMinutes: (Int) -> Unit = {},
    onSplitParts: (Int) -> Unit = {},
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

            Button(onClick = { onAddBookmark(); onDismiss() }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Rounded.BookmarkAdd, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Scene Bookmark at Current Time")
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

            // Explicit Smart Auto-Chapter Controls inside Tools sheet (keeps main HUD clean)
            HorizontalDivider(color = OledBorder)
            Text("Chapters (${state.chapters.size})", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp))
            Button(
                onClick = onGenerateSmartChapters,
                enabled = !state.autoChapterScanning && !state.isAudioOnly,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                if (state.autoChapterScanning) {
                    Text("Scanning scenes…")
                } else {
                    Text("Auto-Generate Smart Chapters")
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(selected = false, onClick = { onSplitIntervalMinutes(5) }, label = { Text("5m") }) }
                item { FilterChip(selected = false, onClick = { onSplitIntervalMinutes(10) }, label = { Text("10m") }) }
                item { FilterChip(selected = false, onClick = { onSplitIntervalMinutes(15) }, label = { Text("15m") }) }
                item { FilterChip(selected = false, onClick = { onSplitParts(8) }, label = { Text("8 Parts") }) }
            }
            if (state.chapters.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.chapters.take(12).forEach { ch ->
                        val active = ch.index == state.currentChapterIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { onJumpToChapter(ch); onDismiss() }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(ch.title, style = MaterialTheme.typography.bodyMedium.copy(color = if (active) MaterialTheme.colorScheme.primary else Color.White))
                            Text(Formatters.formatDurationSeconds(ch.startSeconds), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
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
            Text("Gently fades audio out over the final 5 seconds.", style = MaterialTheme.typography.bodyMedium)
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
fun ChapterAndBookmarksSheet(
    chapters: List<ChapterInfo>,
    currentChapterIndex: Int,
    bookmarks: List<BookmarkItem>,
    onSelectChapter: (ChapterInfo) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSelectBookmark: (BookmarkItem) -> Unit,
    onAddBookmark: () -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by remember { mutableIntStateOf(if (chapters.isNotEmpty()) 0 else 1) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).padding(bottom = 24.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Chapters (${chapters.size})") })
                FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Bookmarks (${bookmarks.size})") })
                Spacer(Modifier.weight(1f))
                if (tab == 0 && chapters.size > 1) {
                    val curChPos = currentChapterIndex.coerceAtLeast(0)
                    IconButton(onClick = onPrevChapter, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, "Previous Chapter", tint = Color.White.copy(alpha = if (curChPos <= 0) 0.35f else 1f))
                    }
                    IconButton(onClick = onNextChapter, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.SkipNext, "Next Chapter", tint = Color.White.copy(alpha = if (curChPos >= chapters.lastIndex) 0.35f else 1f))
                    }
                }
                IconButton(onClick = onAddBookmark, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.BookmarkAdd, "Add Bookmark", tint = MaterialTheme.colorScheme.primary)
                }
            }
            if (tab == 0) {
                if (chapters.isEmpty()) {
                    Text("No embedded chapters found.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(20.dp))
                } else {
                    LazyColumn {
                        items(chapters, key = { it.index }, contentType = { "chapter" }) { chapter ->
                            val isCurrent = chapter.index == currentChapterIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable { onSelectChapter(chapter) }
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(Formatters.formatDurationSeconds(chapter.startSeconds), style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.primary, fontFeatureSettings = "tnum"), modifier = Modifier.width(64.dp))
                                Text(chapter.title, style = MaterialTheme.typography.titleMedium.copy(color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.White, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                if (chapter.isSkipTarget) {
                                    Text("SKIP", style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.primary), modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)).padding(horizontal = 6.dp, vertical = 2.dp))
                                }
                            }
                        }
                    }
                }
            } else {
                if (bookmarks.isEmpty()) {
                    Text("Tap the bookmark icon above to save favorite timestamps.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(20.dp))
                } else {
                    LazyColumn {
                        items(bookmarks, key = { it.id }, contentType = { "bookmark" }) { bm ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { onSelectBookmark(bm) }.padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(Formatters.formatDurationMs(bm.timestampMs), style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.primary, fontFeatureSettings = "tnum"), modifier = Modifier.width(64.dp))
                                Text(bm.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                    Icon(Icons.Rounded.Delete, "Delete bookmark", modifier = Modifier.size(18.dp))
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
