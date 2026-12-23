package com.example.diagnostics

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.util.Locale

/**
 * Zero-permission helpers to open MIUI/HyperOS Autostart, Battery Saver ("No restrictions"),
 * and App Info screens with safe fallbacks for non-MIUI or restricted devices.
 */
object BatteryOptimizationHelper {

    data class ComponentTarget(val packageName: String, val className: String)

    val MIUI_AUTOSTART_TARGETS = listOf(
        ComponentTarget(
            "com.miui.securitycenter",
            "com.miui.permcenter.autostart.AutoStartManagementActivity"
        ),
        ComponentTarget(
            "com.miui.securitycenter",
            "com.miui.permcenter.MainAcitivty"
        )
    )

    val MIUI_BATTERY_TARGETS = listOf(
        ComponentTarget(
            "com.miui.powerkeeper",
            "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
        ),
        ComponentTarget(
            "com.miui.securitycenter",
            "com.miui.powercenter.PowerSettings"
        )
    )

    fun isMiuiManufacturer(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty()
    ): Boolean {
        val m = manufacturer.lowercase(Locale.ROOT)
        val b = brand.lowercase(Locale.ROOT)
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") ||
            b.contains("xiaomi") || b.contains("redmi") || b.contains("poco")
    }

    fun openAutostartSettings(context: Context): Boolean {
        val pkg = context.packageName
        // 1. Try MIUI/HyperOS Autostart management screens
        MIUI_AUTOSTART_TARGETS.forEach { target ->
            val intent = Intent().apply {
                component = ComponentName(target.packageName, target.className)
                putExtra("package_name", pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStart(context, intent)) return true
        }
        // 2. Fallback to App Details Settings where OEM autostart/background options usually live
        return openAppInfoSettings(context)
    }

    fun openBatterySaverSettings(context: Context): Boolean {
        val pkg = context.packageName
        // 1. Try MIUI/HyperOS per-app battery restriction screen directly
        MIUI_BATTERY_TARGETS.forEach { target ->
            val intent = Intent().apply {
                component = ComponentName(target.packageName, target.className)
                putExtra("package_name", pkg)
                putExtra("package_label", pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStart(context, intent)) return true
        }
        // 2. Standard zero-permission Android Battery Optimization list
        val standardIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStart(context, standardIntent)) return true

        // 3. Final fallback: App Info Settings
        return openAppInfoSettings(context)
    }

    fun openAppInfoSettings(context: Context): Boolean {
        val appInfo = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryStart(context, appInfo)
    }

    private fun tryStart(context: Context, intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
