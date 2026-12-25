package com.aether.player.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aether.player.core.model.AdaptiveOrientationWeights
import com.aether.player.core.model.AppSettings
import com.aether.player.core.model.AppThemeMode
import com.aether.player.core.model.AudioDspPreset
import com.aether.player.core.model.AudioEqPreset
import com.aether.player.core.model.AudioOutputMode
import com.aether.player.core.model.BackgroundPlayMode
import com.aether.player.core.model.BluetoothAudioProfile
import com.aether.player.core.model.CustomEqPreset
import com.aether.player.core.model.DefaultOrientation
import com.aether.player.core.model.GlobalSortConfig
import com.aether.player.core.model.GlobalSortField
import com.aether.player.core.model.HwDecMode
import com.aether.player.core.model.LibraryViewMode
import com.aether.player.core.model.NetworkProtocol
import com.aether.player.core.model.NetworkServer
import com.aether.player.core.model.OledAccent
import com.aether.player.core.model.SortDirection
import com.aether.player.core.model.SubtitleFont
import com.aether.player.core.model.UpscalePreset
import com.aether.player.core.model.UpscaleStrength
import com.aether.player.core.model.VideoQualityMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.aetherDataStore by preferencesDataStore(name = "aether_preferences")

class UserPreferences(private val context: Context) {

    val settings: Flow<AppSettings> = context.aetherDataStore.data.map { prefs ->
        val sortField = enumOrDefault(prefs[KEY_GLOBAL_SORT_FIELD], GlobalSortField.NAME)
        val sortDir = enumOrDefault(prefs[KEY_GLOBAL_SORT_DIR], SortDirection.ASC)
        AppSettings(
            globalSort = GlobalSortConfig(field = sortField, direction = sortDir),
            libraryViewMode = enumOrDefault(prefs[KEY_LIBRARY_VIEW_MODE], LibraryViewMode.LIST),
            backgroundPlayMode = enumOrDefault(prefs[KEY_BG_MODE], BackgroundPlayMode.ALWAYS),
            idleStopMinutes = prefs[KEY_IDLE_STOP_MIN] ?: 3,
            gesturesEnabled = prefs[KEY_GESTURES_ENABLED] ?: true,
            doubleTapSeekSec = prefs[KEY_DOUBLE_TAP_SEC] ?: 10,
            holdSpeed = prefs[KEY_HOLD_SPEED] ?: 2.0,
            volumeBoostEnabled = prefs[KEY_VOLUME_BOOST] ?: true,
            autoMatchFrameRate = prefs[KEY_MATCH_FPS] ?: true,
            autoAdaptiveOrientation = prefs[KEY_ADAPTIVE_ORIENT] ?: true,
            defaultOrientation = enumOrDefault(prefs[KEY_DEFAULT_ORIENT], DefaultOrientation.AUTO_BY_RATIO),
            videoQualityMode = enumOrDefault(prefs[KEY_QUALITY_MODE], VideoQualityMode.BATTERY_SAVER),
            upscalePreset = enumOrDefault(prefs[KEY_UPSCALE_PRESET], UpscalePreset.OFF),
            upscaleStrength = enumOrDefault(prefs[KEY_UPSCALE_STRENGTH], UpscaleStrength.BALANCED),
            ambientModeEnabled = prefs[KEY_AMBIENT_MODE] ?: false,
            renderProfile = prefs[KEY_RENDER_PROFILE] ?: "auto",
            debandEnabled = prefs[KEY_DEBAND] ?: true,
            hwdecMode = enumOrDefault(prefs[KEY_HWDEC_MODE], HwDecMode.HW_PLUS),
            audioOutputMode = enumOrDefault(prefs[KEY_AO_MODE], AudioOutputMode.AUDIOTRACK),
            audioDspPreset = enumOrDefault(prefs[KEY_AUDIO_DSP_PRESET], AudioDspPreset.STUDIO_PURE),
            audioEqEnabled = prefs[KEY_EQ_ENABLED] ?: false,
            audioEqPreset = enumOrDefault(prefs[KEY_EQ_PRESET], AudioEqPreset.FLAT),
            audioEqFiveBandDb = parseIntListCsv(prefs[KEY_EQ_FIVE_BAND], 5),
            audioEqPreampDb = prefs[KEY_EQ_PREAMP_DB] ?: 0,
            audioNightMode = prefs[KEY_EQ_NIGHT_MODE] ?: false,
            oledAccent = enumOrDefault(prefs[KEY_OLED_ACCENT], OledAccent.CYAN),
            themeMode = enumOrDefault(prefs[KEY_THEME_MODE], AppThemeMode.OLED_BLACK),
            autoAiUpscale = prefs[KEY_AUTO_AI_UPSCALE] ?: true,
            autoSkipIntroHint = prefs[KEY_SKIP_INTRO] ?: true,
            autoChaptersEnabled = prefs[KEY_AUTO_CHAPTERS] ?: true,
            autoPlayNext = prefs[KEY_AUTO_PLAY_NEXT] ?: true,
            autoResumeAfterUnlock = prefs[KEY_AUTO_RESUME_UNLOCK] ?: true,
            networkCacheMb = prefs[KEY_NET_CACHE_MB] ?: 64,
            customShaderPath = prefs[KEY_SHADER_PATH],
            customShaderName = prefs[KEY_SHADER_NAME],
            customShaderEnabled = prefs[KEY_SHADER_ENABLED] ?: false,
            subFontSize = prefs[KEY_SUB_FONT_SIZE] ?: 48,
            subBorderSize = prefs[KEY_SUB_BORDER_SIZE] ?: 2.5f,
            subPos = prefs[KEY_SUB_POS] ?: 95,
            subCharset = prefs[KEY_SUB_CHARSET] ?: "auto",
            subFontColorHex = prefs[KEY_SUB_COLOR] ?: "#FFFFFFFF",
            subBackgroundEnabled = prefs[KEY_SUB_BG_ENABLED] ?: false,
            subFontName = prefs[KEY_SUB_FONT_NAME] ?: SubtitleFont.JETBRAINS_MONO_SEMIBOLD.mpvFontName,
            subAssOverride = prefs[KEY_SUB_ASS_OVERRIDE] ?: true,
            preferredSubLanguage = prefs[KEY_SUB_LANG] ?: "en",
            openSubtitlesApiKey = prefs[KEY_OPENSUB_API_KEY].orEmpty(),
            subDlApiKey = prefs[KEY_SUBDL_API_KEY].orEmpty(),
            adaptiveWeights = parseAdaptiveWeights(prefs[KEY_ADAPTIVE_WEIGHTS]),
            bluetoothProfiles = parseBluetoothProfiles(prefs[KEY_BT_PROFILES]),
            customEqPresets = parseCustomEqPresets(prefs[KEY_CUSTOM_EQ_PRESETS]),
            networkServers = parseNetworkServers(prefs[KEY_NETWORK_SERVERS]),
        )
    }

    val globalSort: Flow<GlobalSortConfig> = settings.map { it.globalSort }

    suspend fun setGlobalSort(config: GlobalSortConfig) = edit {
        it[KEY_GLOBAL_SORT_FIELD] = config.field.name
        it[KEY_GLOBAL_SORT_DIR] = config.direction.name
    }

    suspend fun setLibraryViewMode(mode: LibraryViewMode) = edit { it[KEY_LIBRARY_VIEW_MODE] = mode.name }
    suspend fun toggleLibraryViewMode() = edit { prefs ->
        val current = enumOrDefault(prefs[KEY_LIBRARY_VIEW_MODE], LibraryViewMode.LIST)
        val next = if (current == LibraryViewMode.LIST) LibraryViewMode.POSTER_GRID else LibraryViewMode.LIST
        prefs[KEY_LIBRARY_VIEW_MODE] = next.name
    }
    suspend fun setBackgroundPlayMode(mode: BackgroundPlayMode) = edit { it[KEY_BG_MODE] = mode.name }
    suspend fun setIdleStopMinutes(minutes: Int) = edit { it[KEY_IDLE_STOP_MIN] = minutes }
    suspend fun setGesturesEnabled(enabled: Boolean) = edit { it[KEY_GESTURES_ENABLED] = enabled }
    suspend fun setDoubleTapSeekSec(sec: Int) = edit { it[KEY_DOUBLE_TAP_SEC] = sec }
    suspend fun setHoldSpeed(speed: Double) = edit { it[KEY_HOLD_SPEED] = speed }
    suspend fun setVolumeBoostEnabled(enabled: Boolean) = edit { it[KEY_VOLUME_BOOST] = enabled }
    suspend fun setAutoMatchFrameRate(enabled: Boolean) = edit { it[KEY_MATCH_FPS] = enabled }
    suspend fun setAutoAdaptiveOrientation(enabled: Boolean) = edit { it[KEY_ADAPTIVE_ORIENT] = enabled }
    suspend fun setDefaultOrientation(orient: DefaultOrientation) = edit { it[KEY_DEFAULT_ORIENT] = orient.name }
    suspend fun setVideoQualityMode(mode: VideoQualityMode) = edit { it[KEY_QUALITY_MODE] = mode.name }
    suspend fun setUpscalePreset(preset: UpscalePreset) = edit { it[KEY_UPSCALE_PRESET] = preset.name }
    suspend fun setUpscaleStrength(strength: UpscaleStrength) = edit { it[KEY_UPSCALE_STRENGTH] = strength.name }
    suspend fun setAmbientModeEnabled(enabled: Boolean) = edit { it[KEY_AMBIENT_MODE] = enabled }
    suspend fun getLastMediaStoreVersion(): String =
        context.aetherDataStore.data.map { it[KEY_MEDIASTORE_VERSION].orEmpty() }.firstOrNull().orEmpty()
    suspend fun setLastMediaStoreVersion(version: String) = edit { it[KEY_MEDIASTORE_VERSION] = version }
    suspend fun setRenderProfile(profile: String) = edit { it[KEY_RENDER_PROFILE] = profile }
    suspend fun setDebandEnabled(enabled: Boolean) = edit { it[KEY_DEBAND] = enabled }
    suspend fun setHwDecMode(mode: HwDecMode) = edit { it[KEY_HWDEC_MODE] = mode.name }
    suspend fun setAudioOutputMode(mode: AudioOutputMode) = edit { it[KEY_AO_MODE] = mode.name }
    suspend fun setAudioDspPreset(preset: AudioDspPreset) = edit { it[KEY_AUDIO_DSP_PRESET] = preset.name }
    suspend fun setAudioEqState(enabled: Boolean, preset: AudioEqPreset, fiveBandDb: List<Int>, preampDb: Int, nightMode: Boolean) = edit {
        it[KEY_EQ_ENABLED] = enabled
        it[KEY_EQ_PRESET] = preset.name
        it[KEY_EQ_FIVE_BAND] = fiveBandDb.take(5).joinToString(",")
        it[KEY_EQ_PREAMP_DB] = preampDb.coerceIn(-12, 12)
        it[KEY_EQ_NIGHT_MODE] = nightMode
    }
    suspend fun setOledAccent(accent: OledAccent) = edit { it[KEY_OLED_ACCENT] = accent.name }
    suspend fun setThemeMode(mode: AppThemeMode) = edit { it[KEY_THEME_MODE] = mode.name }
    suspend fun setAutoAiUpscale(enabled: Boolean) = edit { it[KEY_AUTO_AI_UPSCALE] = enabled }
    suspend fun setAutoSkipIntroHint(enabled: Boolean) = edit { it[KEY_SKIP_INTRO] = enabled }
    suspend fun setAutoChaptersEnabled(enabled: Boolean) = edit { it[KEY_AUTO_CHAPTERS] = enabled }
    suspend fun setAutoPlayNext(enabled: Boolean) = edit { it[KEY_AUTO_PLAY_NEXT] = enabled }
    suspend fun setAutoResumeAfterUnlock(enabled: Boolean) = edit { it[KEY_AUTO_RESUME_UNLOCK] = enabled }
    suspend fun setNetworkCacheMb(mb: Int) = edit { it[KEY_NET_CACHE_MB] = mb }
    suspend fun setSubFontSize(size: Int) = edit { it[KEY_SUB_FONT_SIZE] = size }
    suspend fun setSubBorderSize(size: Float) = edit { it[KEY_SUB_BORDER_SIZE] = size }
    suspend fun setSubPos(pos: Int) = edit { it[KEY_SUB_POS] = pos }
    suspend fun setSubCharset(charset: String) = edit { it[KEY_SUB_CHARSET] = charset }
    suspend fun setSubFontColorHex(hex: String) = edit { it[KEY_SUB_COLOR] = hex }
    suspend fun setSubBackgroundEnabled(enabled: Boolean) = edit { it[KEY_SUB_BG_ENABLED] = enabled }
    suspend fun setSubFontName(fontName: String) = edit { it[KEY_SUB_FONT_NAME] = fontName }
    suspend fun setSubAssOverride(override: Boolean) = edit { it[KEY_SUB_ASS_OVERRIDE] = override }
    suspend fun setPreferredSubLanguage(lang: String) = edit { it[KEY_SUB_LANG] = lang }
    suspend fun setOpenSubtitlesApiKey(key: String) = edit { it[KEY_OPENSUB_API_KEY] = key.trim() }
    suspend fun setSubDlApiKey(key: String) = edit { it[KEY_SUBDL_API_KEY] = key.trim() }

    suspend fun saveCustomEqPreset(preset: CustomEqPreset) = edit { prefs ->
        val current = parseCustomEqPresets(prefs[KEY_CUSTOM_EQ_PRESETS]).toMutableList()
        current.removeAll { it.name.equals(preset.name, ignoreCase = true) }
        current.add(preset)
        val arr = JSONArray()
        current.forEach { p ->
            val bands = JSONArray().apply { p.bandsDb.forEach { put(it) } }
            arr.put(JSONObject().put("n", p.name).put("b", bands))
        }
        prefs[KEY_CUSTOM_EQ_PRESETS] = arr.toString()
    }

    suspend fun deleteCustomEqPreset(name: String) = edit { prefs ->
        val current = parseCustomEqPresets(prefs[KEY_CUSTOM_EQ_PRESETS]).filterNot { it.name == name }
        val arr = JSONArray()
        current.forEach { p ->
            val bands = JSONArray().apply { p.bandsDb.forEach { put(it) } }
            arr.put(JSONObject().put("n", p.name).put("b", bands))
        }
        prefs[KEY_CUSTOM_EQ_PRESETS] = arr.toString()
    }

    suspend fun saveAdaptiveWeights(weights: AdaptiveOrientationWeights) = edit {
        val obj = JSONObject()
            .put("we", weights.wEffectiveAspect.toDouble())
            .put("wa", weights.wActiveAspect.toDouble())
            .put("wb", weights.wBlackBarRatio.toDouble())
            .put("wd", weights.wDurationNorm.toDouble())
            .put("wf", weights.wFolderPortraitHint.toDouble())
            .put("b", weights.bias.toDouble())
            .put("buckets", weights.bucketBiasJson)
        it[KEY_ADAPTIVE_WEIGHTS] = obj.toString()
    }

    suspend fun setCustomShader(path: String?, name: String?, enabled: Boolean) = edit {
        if (path == null) {
            it.remove(KEY_SHADER_PATH)
            it.remove(KEY_SHADER_NAME)
            it[KEY_SHADER_ENABLED] = false
        } else {
            it[KEY_SHADER_PATH] = path
            it[KEY_SHADER_NAME] = name ?: path.substringAfterLast('/')
            it[KEY_SHADER_ENABLED] = enabled
        }
    }

    suspend fun setCustomShaderEnabled(enabled: Boolean) = edit { it[KEY_SHADER_ENABLED] = enabled }

    suspend fun upsertBluetoothProfile(profile: BluetoothAudioProfile) = edit { prefs ->
        val current = parseBluetoothProfiles(prefs[KEY_BT_PROFILES]).toMutableList()
        current.removeAll { it.deviceKey == profile.deviceKey }
        current.add(profile)
        prefs[KEY_BT_PROFILES] = serializeBluetoothProfiles(current)
    }

    suspend fun deleteBluetoothProfile(deviceKey: String) = edit { prefs ->
        val current = parseBluetoothProfiles(prefs[KEY_BT_PROFILES]).filterNot { it.deviceKey == deviceKey }
        prefs[KEY_BT_PROFILES] = serializeBluetoothProfiles(current)
    }

    suspend fun upsertNetworkServer(server: NetworkServer) = edit { prefs ->
        val current = parseNetworkServers(prefs[KEY_NETWORK_SERVERS]).toMutableList()
        current.removeAll { it.id == server.id }
        current.add(server)
        prefs[KEY_NETWORK_SERVERS] = serializeNetworkServers(current)
    }

    suspend fun deleteNetworkServer(serverId: String) = edit { prefs ->
        val current = parseNetworkServers(prefs[KEY_NETWORK_SERVERS]).filterNot { it.id == serverId }
        prefs[KEY_NETWORK_SERVERS] = serializeNetworkServers(current)
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.aetherDataStore.edit(block)
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == raw } ?: default

    private fun parseCustomEqPresets(raw: String?): List<CustomEqPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                val bArr = obj.getJSONArray("b")
                CustomEqPreset(
                    name = obj.getString("n"),
                    bandsDb = List(bArr.length()) { j -> bArr.getInt(j) },
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun parseAdaptiveWeights(raw: String?): AdaptiveOrientationWeights {
        if (raw.isNullOrBlank()) return AdaptiveOrientationWeights()
        return runCatching {
            val obj = JSONObject(raw)
            AdaptiveOrientationWeights(
                wEffectiveAspect = obj.optDouble("we", 2.6).toFloat(),
                wActiveAspect = obj.optDouble("wa", 3.2).toFloat(),
                wBlackBarRatio = obj.optDouble("wb", 0.0).toFloat(),
                wDurationNorm = obj.optDouble("wd", 0.45).toFloat(),
                wFolderPortraitHint = obj.optDouble("wf", -1.2).toFloat(),
                bias = obj.optDouble("b", -5.6).toFloat(),
                bucketBiasJson = obj.optString("buckets", "{}"),
            )
        }.getOrDefault(AdaptiveOrientationWeights())
    }

    private fun parseBluetoothProfiles(raw: String?): List<BluetoothAudioProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                BluetoothAudioProfile(obj.getString("k"), obj.getString("n"), obj.getLong("d"))
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeBluetoothProfiles(profiles: List<BluetoothAudioProfile>): String {
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(JSONObject().put("k", p.deviceKey).put("n", p.deviceName).put("d", p.delayMs))
        }
        return arr.toString()
    }

    private fun parseNetworkServers(raw: String?): List<NetworkServer> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                NetworkServer(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    protocol = enumOrDefault(obj.optString("proto"), NetworkProtocol.SMB),
                    host = obj.getString("host"),
                    port = obj.optInt("port", 445),
                    shareOrPath = obj.optString("share"),
                    username = obj.optString("user"),
                    password = obj.optString("pass"),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeNetworkServers(servers: List<NetworkServer>): String {
        val arr = JSONArray()
        servers.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("proto", s.protocol.name)
                    .put("host", s.host)
                    .put("port", s.port)
                    .put("share", s.shareOrPath)
                    .put("user", s.username)
                    .put("pass", s.password),
            )
        }
        return arr.toString()
    }

    private companion object {
        val KEY_GLOBAL_SORT_FIELD = stringPreferencesKey("global_sort_field")
        val KEY_GLOBAL_SORT_DIR = stringPreferencesKey("global_sort_dir")
        val KEY_LIBRARY_VIEW_MODE = stringPreferencesKey("library_view_mode")
        val KEY_BG_MODE = stringPreferencesKey("bg_play_mode")
        val KEY_IDLE_STOP_MIN = intPreferencesKey("idle_stop_min")
        val KEY_GESTURES_ENABLED = booleanPreferencesKey("gestures_enabled")
        val KEY_DOUBLE_TAP_SEC = intPreferencesKey("double_tap_sec")
        val KEY_HOLD_SPEED = doublePreferencesKey("hold_speed")
        val KEY_VOLUME_BOOST = booleanPreferencesKey("volume_boost")
        val KEY_MATCH_FPS = booleanPreferencesKey("match_fps")
        val KEY_ADAPTIVE_ORIENT = booleanPreferencesKey("adaptive_orient")
        val KEY_DEFAULT_ORIENT = stringPreferencesKey("default_orient")
        val KEY_UPSCALE_PRESET = stringPreferencesKey("upscale_preset")
        val KEY_UPSCALE_STRENGTH = stringPreferencesKey("upscale_strength")
        val KEY_AMBIENT_MODE = booleanPreferencesKey("ambient_mode")
        val KEY_MEDIASTORE_VERSION = stringPreferencesKey("mediastore_version")
        val KEY_RENDER_PROFILE = stringPreferencesKey("render_profile")
        val KEY_ADAPTIVE_WEIGHTS = stringPreferencesKey("adaptive_orient_weights")
        val KEY_QUALITY_MODE = stringPreferencesKey("quality_mode")
        val KEY_DEBAND = booleanPreferencesKey("deband")
        val KEY_HWDEC_MODE = stringPreferencesKey("hwdec_mode")
        val KEY_AO_MODE = stringPreferencesKey("ao_mode")
        val KEY_AUDIO_DSP_PRESET = stringPreferencesKey("audio_dsp_preset")
        val KEY_EQ_ENABLED = booleanPreferencesKey("audio_eq_enabled")
        val KEY_EQ_PRESET = stringPreferencesKey("audio_eq_preset")
        val KEY_EQ_FIVE_BAND = stringPreferencesKey("audio_eq_five_band")
        val KEY_EQ_PREAMP_DB = intPreferencesKey("audio_eq_preamp_db")
        val KEY_EQ_NIGHT_MODE = booleanPreferencesKey("audio_eq_night_mode")
        val KEY_OLED_ACCENT = stringPreferencesKey("oled_accent")
        val KEY_THEME_MODE = stringPreferencesKey("app_theme_mode")
        val KEY_AUTO_AI_UPSCALE = booleanPreferencesKey("auto_ai_upscale")
        val KEY_SKIP_INTRO = booleanPreferencesKey("skip_intro")
        val KEY_AUTO_CHAPTERS = booleanPreferencesKey("auto_chapters_enabled")
        val KEY_AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val KEY_NET_CACHE_MB = intPreferencesKey("net_cache_mb")
        val KEY_SHADER_PATH = stringPreferencesKey("shader_path")
        val KEY_SHADER_NAME = stringPreferencesKey("shader_name")
        val KEY_SHADER_ENABLED = booleanPreferencesKey("shader_enabled")
        val KEY_SUB_FONT_SIZE = intPreferencesKey("sub_font_size")
        val KEY_SUB_BORDER_SIZE = floatPreferencesKey("sub_border_size")
        val KEY_SUB_POS = intPreferencesKey("sub_pos")
        val KEY_SUB_CHARSET = stringPreferencesKey("sub_charset")
        val KEY_SUB_COLOR = stringPreferencesKey("sub_color")
        val KEY_SUB_BG_ENABLED = booleanPreferencesKey("sub_bg_enabled")
        val KEY_SUB_FONT_NAME = stringPreferencesKey("sub_font_name")
        val KEY_SUB_ASS_OVERRIDE = booleanPreferencesKey("sub_ass_override")
        val KEY_SUB_LANG = stringPreferencesKey("sub_lang")
        val KEY_OPENSUB_API_KEY = stringPreferencesKey("opensub_api_key")
        val KEY_SUBDL_API_KEY = stringPreferencesKey("subdl_api_key")
        val KEY_AUTO_RESUME_UNLOCK = booleanPreferencesKey("auto_resume_unlock")
        val KEY_BT_PROFILES = stringPreferencesKey("bt_profiles")
        val KEY_CUSTOM_EQ_PRESETS = stringPreferencesKey("custom_eq_presets")
        val KEY_NETWORK_SERVERS = stringPreferencesKey("network_servers")
    }

    private fun parseIntListCsv(raw: String?, expectedSize: Int): List<Int> {
        if (raw.isNullOrBlank()) return List(expectedSize) { 0 }
        val parsed = raw.split(',').mapNotNull { it.trim().toIntOrNull() }
        return List(expectedSize) { idx -> parsed.getOrElse(idx) { 0 }.coerceIn(-12, 12) }
    }
}
