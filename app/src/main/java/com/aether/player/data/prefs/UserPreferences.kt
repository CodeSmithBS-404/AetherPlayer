package com.aether.player.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aether.player.core.model.AppSettings
import com.aether.player.core.model.AudioOutputMode
import com.aether.player.core.model.BackgroundPlayMode
import com.aether.player.core.model.BluetoothAudioProfile
import com.aether.player.core.model.HwDecMode
import com.aether.player.core.model.LibrarySort
import com.aether.player.core.model.NetworkProtocol
import com.aether.player.core.model.NetworkServer
import com.aether.player.core.model.OledAccent
import com.aether.player.core.model.VideoQualityMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.aetherDataStore by preferencesDataStore(name = "aether_preferences")

class UserPreferences(private val context: Context) {

    val settings: Flow<AppSettings> = context.aetherDataStore.data.map { prefs ->
        AppSettings(
            librarySort = enumOrDefault(prefs[KEY_LIBRARY_SORT], LibrarySort.DATE_DESC),
            backgroundPlayMode = enumOrDefault(prefs[KEY_BG_MODE], BackgroundPlayMode.ALWAYS),
            idleStopMinutes = prefs[KEY_IDLE_STOP_MIN] ?: 3,
            gesturesEnabled = prefs[KEY_GESTURES_ENABLED] ?: true,
            doubleTapSeekSec = prefs[KEY_DOUBLE_TAP_SEC] ?: 10,
            holdSpeed = prefs[KEY_HOLD_SPEED] ?: 2.0,
            volumeBoostEnabled = prefs[KEY_VOLUME_BOOST] ?: true,
            autoMatchFrameRate = prefs[KEY_MATCH_FPS] ?: true,
            videoQualityMode = enumOrDefault(prefs[KEY_QUALITY_MODE], VideoQualityMode.BATTERY_SAVER),
            debandEnabled = prefs[KEY_DEBAND] ?: false,
            hwdecMode = enumOrDefault(prefs[KEY_HWDEC_MODE], HwDecMode.HW_PLUS),
            audioOutputMode = enumOrDefault(prefs[KEY_AO_MODE], AudioOutputMode.AUDIOTRACK),
            oledAccent = enumOrDefault(prefs[KEY_OLED_ACCENT], OledAccent.CYAN),
            autoSkipIntroHint = prefs[KEY_SKIP_INTRO] ?: true,
            networkCacheMb = prefs[KEY_NET_CACHE_MB] ?: 64,
            customShaderPath = prefs[KEY_SHADER_PATH],
            customShaderName = prefs[KEY_SHADER_NAME],
            customShaderEnabled = prefs[KEY_SHADER_ENABLED] ?: false,
            subFontSize = prefs[KEY_SUB_FONT_SIZE] ?: 48,
            subBorderSize = prefs[KEY_SUB_BORDER_SIZE] ?: 2.5f,
            subPos = prefs[KEY_SUB_POS] ?: 95,
            subCharset = prefs[KEY_SUB_CHARSET] ?: "auto",
            bluetoothProfiles = parseBluetoothProfiles(prefs[KEY_BT_PROFILES]),
            networkServers = parseNetworkServers(prefs[KEY_NETWORK_SERVERS]),
        )
    }

    val librarySort: Flow<LibrarySort> = settings.map { it.librarySort }

    suspend fun setLibrarySort(sort: LibrarySort) = edit { it[KEY_LIBRARY_SORT] = sort.name }
    suspend fun setBackgroundPlayMode(mode: BackgroundPlayMode) = edit { it[KEY_BG_MODE] = mode.name }
    suspend fun setIdleStopMinutes(minutes: Int) = edit { it[KEY_IDLE_STOP_MIN] = minutes }
    suspend fun setGesturesEnabled(enabled: Boolean) = edit { it[KEY_GESTURES_ENABLED] = enabled }
    suspend fun setDoubleTapSeekSec(sec: Int) = edit { it[KEY_DOUBLE_TAP_SEC] = sec }
    suspend fun setHoldSpeed(speed: Double) = edit { it[KEY_HOLD_SPEED] = speed }
    suspend fun setVolumeBoostEnabled(enabled: Boolean) = edit { it[KEY_VOLUME_BOOST] = enabled }
    suspend fun setAutoMatchFrameRate(enabled: Boolean) = edit { it[KEY_MATCH_FPS] = enabled }
    suspend fun setVideoQualityMode(mode: VideoQualityMode) = edit { it[KEY_QUALITY_MODE] = mode.name }
    suspend fun setDebandEnabled(enabled: Boolean) = edit { it[KEY_DEBAND] = enabled }
    suspend fun setHwDecMode(mode: HwDecMode) = edit { it[KEY_HWDEC_MODE] = mode.name }
    suspend fun setAudioOutputMode(mode: AudioOutputMode) = edit { it[KEY_AO_MODE] = mode.name }
    suspend fun setOledAccent(accent: OledAccent) = edit { it[KEY_OLED_ACCENT] = accent.name }
    suspend fun setAutoSkipIntroHint(enabled: Boolean) = edit { it[KEY_SKIP_INTRO] = enabled }
    suspend fun setNetworkCacheMb(mb: Int) = edit { it[KEY_NET_CACHE_MB] = mb }
    suspend fun setSubFontSize(size: Int) = edit { it[KEY_SUB_FONT_SIZE] = size }
    suspend fun setSubBorderSize(size: Float) = edit { it[KEY_SUB_BORDER_SIZE] = size }
    suspend fun setSubPos(pos: Int) = edit { it[KEY_SUB_POS] = pos }
    suspend fun setSubCharset(charset: String) = edit { it[KEY_SUB_CHARSET] = charset }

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

    suspend fun setCustomShaderEnabled(enabled: Boolean) = edit {
        it[KEY_SHADER_ENABLED] = enabled
    }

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

    private fun parseBluetoothProfiles(raw: String?): List<BluetoothAudioProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                BluetoothAudioProfile(
                    deviceKey = obj.getString("k"),
                    deviceName = obj.getString("n"),
                    delayMs = obj.getLong("d"),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeBluetoothProfiles(profiles: List<BluetoothAudioProfile>): String {
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(
                JSONObject()
                    .put("k", p.deviceKey)
                    .put("n", p.deviceName)
                    .put("d", p.delayMs),
            )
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
        val KEY_LIBRARY_SORT = stringPreferencesKey("library_sort")
        val KEY_BG_MODE = stringPreferencesKey("bg_play_mode")
        val KEY_IDLE_STOP_MIN = intPreferencesKey("idle_stop_min")
        val KEY_GESTURES_ENABLED = booleanPreferencesKey("gestures_enabled")
        val KEY_DOUBLE_TAP_SEC = intPreferencesKey("double_tap_sec")
        val KEY_HOLD_SPEED = doublePreferencesKey("hold_speed")
        val KEY_VOLUME_BOOST = booleanPreferencesKey("volume_boost")
        val KEY_MATCH_FPS = booleanPreferencesKey("match_fps")
        val KEY_QUALITY_MODE = stringPreferencesKey("quality_mode")
        val KEY_DEBAND = booleanPreferencesKey("deband")
        val KEY_HWDEC_MODE = stringPreferencesKey("hwdec_mode")
        val KEY_AO_MODE = stringPreferencesKey("ao_mode")
        val KEY_OLED_ACCENT = stringPreferencesKey("oled_accent")
        val KEY_SKIP_INTRO = booleanPreferencesKey("skip_intro")
        val KEY_NET_CACHE_MB = intPreferencesKey("net_cache_mb")
        val KEY_SHADER_PATH = stringPreferencesKey("shader_path")
        val KEY_SHADER_NAME = stringPreferencesKey("shader_name")
        val KEY_SHADER_ENABLED = booleanPreferencesKey("shader_enabled")
        val KEY_SUB_FONT_SIZE = intPreferencesKey("sub_font_size")
        val KEY_SUB_BORDER_SIZE = floatPreferencesKey("sub_border_size")
        val KEY_SUB_POS = intPreferencesKey("sub_pos")
        val KEY_SUB_CHARSET = stringPreferencesKey("sub_charset")
        val KEY_BT_PROFILES = stringPreferencesKey("bt_profiles")
        val KEY_NETWORK_SERVERS = stringPreferencesKey("network_servers")
    }
}
