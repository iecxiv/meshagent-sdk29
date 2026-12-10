package com.meshcentral.agent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager

// Optional (Settings > "Disconnect in standby", off by default): drops the server connection while the screen is
// off (TV standby) and restores it when the screen turns on. Does nothing while a remote session is active.
object StandbyPolicy {
    private const val PREFS = "standby_policy"
    private const val KEY_PAUSED = "paused"
    private var receiver: BroadcastReceiver? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun enabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean("pref_disconnect_standby", false)

    fun isPaused(context: Context): Boolean = prefs(context).getBoolean(KEY_PAUSED, false)

    fun register(context: Context) {
        if (receiver != null) return
        val appContext = context.applicationContext
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> screenOff(appContext)
                    Intent.ACTION_SCREEN_ON -> resume(appContext)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(appContext, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiver = r
        val power = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (power.isInteractive) resume(appContext)
    }

    fun unregister(context: Context) {
        val r = receiver ?: return
        receiver = null
        try {
            context.applicationContext.unregisterReceiver(r)
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun screenOff(context: Context) {
        if (!enabled(context) || AgentController.enterpriseEnforced || meshAgent == null) return
        if (AgentController.hasActiveDesktopTunnel() || AgentController.activeSessionUsers().isNotEmpty()) return
        prefs(context).edit().putBoolean(KEY_PAUSED, true).apply()
        AgentForegroundService.disconnect(context)
    }

    private fun resume(context: Context) {
        if (!prefs(context).getBoolean(KEY_PAUSED, false)) return
        prefs(context).edit().putBoolean(KEY_PAUSED, false).apply()
        AgentForegroundService.connect(context)
    }
}
