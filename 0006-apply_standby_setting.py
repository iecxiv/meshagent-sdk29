#!/usr/bin/env python3
"""Opcion de Ajustes "Disconnect in standby" (desactivada por defecto): desconecta el agente al apagarse la pantalla
(standby de la TV) y lo reconecta al encenderla. No hace nada durante una sesion remota.

Anade StandbyPolicy.kt, un SwitchPreference en root_preferences.xml y engancha el servicio y AgentRuntime.kt.
Uso desde la raiz del repo:  python3 apply_standby_setting.py
"""
import pathlib, sys

JAVA = pathlib.Path("app/src/main/java/com/meshcentral/agent")
SERVICE = JAVA / "AgentForegroundService.kt"
RUNTIME = JAVA / "AgentRuntime.kt"
PREFS = pathlib.Path("app/src/main/res/xml/root_preferences.xml")
NEWFILE = JAVA / "StandbyPolicy.kt"

for p in (SERVICE, RUNTIME, PREFS):
    if not p.exists():
        sys.exit(f"No encuentro {p}. Ejecuta el script desde la raiz del repositorio.")
if NEWFILE.exists():
    sys.exit("StandbyPolicy.kt ya existe: el parche ya parece aplicado.")

KT = r"""package com.meshcentral.agent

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
"""

SWITCH = (
    '        <SwitchPreferenceCompat\n'
    '            app:key="pref_disconnect_standby"\n'
    '            app:title="Disconnect in standby"\n'
    '            app:summaryOn="Disconnected from the server while the screen is off"\n'
    '            app:summaryOff="Stays connected while the screen is off"\n'
    '            app:defaultValue="false" />\n'
)
ANCHOR_PREFS = (
    '            app:summaryOff="@string/session_notification_off"\n'
    '            app:defaultValue="false"\n'
    '            app:useSimpleSummaryProvider="true" />\n'
)

EDITS = [
    (SERVICE, "        AgentController.attachService(this)\n        createNotificationChannel(this)\n    }\n",
              "        AgentController.attachService(this)\n        createNotificationChannel(this)\n        StandbyPolicy.register(this)\n    }\n"),
    (SERVICE, "        AgentController.detachService(this)\n        super.onDestroy()\n",
              "        StandbyPolicy.unregister(this)\n        AgentController.detachService(this)\n        super.onDestroy()\n"),
    (RUNTIME, "        return meshAgent != null || shouldAutoStart() || hasActiveDesktopTunnel()\n",
              "        return meshAgent != null || shouldAutoStart() || hasActiveDesktopTunnel() || StandbyPolicy.isPaused(appContext)\n"),
    (PREFS, ANCHOR_PREFS, ANCHOR_PREFS + SWITCH),
]

state = {}
for path in {e[0] for e in EDITS}:
    raw = path.read_text(encoding="utf-8")
    state[path] = ("\r\n" in raw, raw.replace("\r\n", "\n"))
for path, old, new in EDITS:
    crlf, text = state[path]
    if text.count(old) != 1:
        sys.exit(f"{path}: ancla encontrada {text.count(old)} veces (se esperaba 1). No se modifica nada.")
    state[path] = (crlf, text.replace(old, new, 1))

for path, (crlf, text) in state.items():
    path.write_text(text.replace("\n", "\r\n") if crlf else text, encoding="utf-8", newline="")
NEWFILE.write_text(KT, encoding="utf-8", newline="")
print("Listo: StandbyPolicy.kt creado y 3 archivos modificados.")
