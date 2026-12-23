package com.aether.player.player

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveAudioRoute(
    val deviceKey: String,
    val deviceName: String,
    val isBluetooth: Boolean,
)

/**
 * Monitors active Android audio output routes via [AudioDeviceCallback] so
 * per-Bluetooth-device lip-sync delay profiles apply instantaneously when switching outputs.
 */
class BluetoothAudioMonitor(context: Context) {

    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var registered = false

    private val _activeRoute = MutableStateFlow(resolveCurrentRoute())
    val activeRoute: StateFlow<ActiveAudioRoute> = _activeRoute.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            _activeRoute.value = resolveCurrentRoute()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            _activeRoute.value = resolveCurrentRoute()
        }
    }

    fun start() {
        if (registered) return
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        _activeRoute.value = resolveCurrentRoute()
        registered = true
    }

    fun stop() {
        if (!registered) return
        runCatching { audioManager.unregisterAudioDeviceCallback(callback) }
        registered = false
    }

    fun refreshNow(): ActiveAudioRoute {
        val route = resolveCurrentRoute()
        _activeRoute.value = route
        return route
    }

    private fun resolveCurrentRoute(): ActiveAudioRoute {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        // Prioritize active Bluetooth outputs first (BLE Headset / A2DP / SCO)
        val btDevice = outputs.firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        }
        if (btDevice != null) {
            val rawName = btDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
            val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { btDevice.address }.getOrNull().orEmpty()
            } else {
                ""
            }
            val key = if (addr.isNotBlank() && addr != "00:00:00:00:00:00") {
                "bt_$addr"
            } else {
                "bt_${rawName.lowercase().replace(Regex("[^a-z0-9]"), "_")}"
            }
            return ActiveAudioRoute(deviceKey = key, deviceName = rawName, isBluetooth = true)
        }

        val wired = outputs.firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                device.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        if (wired != null) {
            val rawName = wired.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Wired / USB Audio"
            return ActiveAudioRoute(deviceKey = "wired", deviceName = rawName, isBluetooth = false)
        }

        return ActiveAudioRoute(deviceKey = "speaker", deviceName = "Device Speaker", isBluetooth = false)
    }
}
