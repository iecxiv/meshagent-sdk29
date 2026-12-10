package com.meshcentral.agent

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

// The accessibility and battery screens are missing on many Android TV builds, so these dialogs
// explain the one adb command each setting needs.
object AdbSetupDialog {
    enum class Kind { ACCESSIBILITY, BATTERY }

    fun command(context: Context, kind: Kind): String = when (kind) {
        Kind.ACCESSIBILITY -> "adb -s DEVICE_IP shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"
        Kind.BATTERY -> "adb -s DEVICE_IP shell dumpsys deviceidle whitelist +${context.packageName}"
    }

    // Both dialogs also list the two appops grants that remote desktop needs on Android 10.
    fun commands(context: Context, kind: Kind): List<String> = listOf(
        command(context, kind),
        "adb -s DEVICE_IP shell appops set ${context.packageName} PROJECT_MEDIA allow",
        "adb -s DEVICE_IP shell appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow"
    )

    // Works only once WRITE_SECURE_SETTINGS has been granted with adb.
    fun enableAccessibilityIfPermitted(context: Context): Boolean {
        if (context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) return false
        return try {
            val component = ComponentName(context, MeshAccessibilityService::class.java)
            val resolver = context.contentResolver
            val current = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val services = current.split(':').filter { it.isNotBlank() }
            if (services.none { ComponentName.unflattenFromString(it) == component }) {
                Settings.Secure.putString(
                    resolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    (services + component.flattenToString()).joinToString(":")
                )
            }
            Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        } catch (_: Exception) {
            false
        }
    }

    // Enables the service when allowed, otherwise explains how to grant the permission.
    fun openAccessibility(context: Context) {
        if (enableAccessibilityIfPermitted(context)) {
            Toast.makeText(context, "Accessibility service enabled", Toast.LENGTH_SHORT).show()
        } else {
            show(context, Kind.ACCESSIBILITY)
        }
    }

    // Initial setup prompt: one dialog with the commands for whatever is still missing.
    fun showSetup(context: Context, accessibilityMissing: Boolean, batteryMissing: Boolean) {
        var needAccessibility = accessibilityMissing
        if (needAccessibility && enableAccessibilityIfPermitted(context)) {
            Toast.makeText(context, "Accessibility service enabled", Toast.LENGTH_SHORT).show()
            needAccessibility = false
        }
        if (!needAccessibility && !batteryMissing) return
        val commands = ArrayList<String>()
        if (needAccessibility) commands.add(command(context, Kind.ACCESSIBILITY))
        if (batteryMissing) commands.add(command(context, Kind.BATTERY))
        commands.add("adb -s DEVICE_IP shell appops set ${context.packageName} PROJECT_MEDIA allow")
        commands.add("adb -s DEVICE_IP shell appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        AlertDialog.Builder(context)
            .setTitle("How to enable")
            .setMessage("Run these commands from a computer, replacing DEVICE_IP with this device's IP address:\n\n" + commands.joinToString("\n\n"))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    fun show(context: Context, kind: Kind) {
        val title = if (kind == Kind.ACCESSIBILITY) "Accessibility" else "Battery optimization"
        val intro = if (kind == Kind.ACCESSIBILITY) {
            "Run these commands once from a computer, replacing DEVICE_IP with this device's IP address. After the first one, open this option again and the service is enabled:"
        } else {
            "Run this command from a computer, replacing DEVICE_IP with this device's IP address:"
        }
        AlertDialog.Builder(context)
            .setTitle(title)
            .setMessage(intro + "\n\n" + (if (kind == Kind.BATTERY) listOf(command(context, kind)) else commands(context, kind)).joinToString("\n\n"))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }
}
