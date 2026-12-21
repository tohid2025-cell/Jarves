package com.example.voice

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/**
 * Checks whether wired, USB, or Bluetooth earphones/headsets are connected so
 * voice enrollment enforces using the phone's built-in microphone only.
 * Uses AudioManager.getDevices() — requires no runtime permissions.
 */
object AudioDeviceHelper {

    fun isEarphoneDeviceType(deviceType: Int): Boolean {
        if (deviceType == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            deviceType == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            deviceType == AudioDeviceInfo.TYPE_USB_HEADSET ||
            deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        ) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (deviceType == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                deviceType == AudioDeviceInfo.TYPE_BLE_SPEAKER
            ) {
                return true
            }
        }
        return false
    }

    fun areEarphonesConnected(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return try {
            val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS or AudioManager.GET_DEVICES_INPUTS)
            devices.any { isEarphoneDeviceType(it.type) }
        } catch (_: Exception) {
            false
        }
    }
}
