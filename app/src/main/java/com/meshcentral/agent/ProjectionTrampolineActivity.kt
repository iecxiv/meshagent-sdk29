package com.meshcentral.agent

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

// Invisible bridge: the agent service cannot show the system screen-capture prompt on Android 10
// unless an activity is in front, so it starts this translucent one, which asks and finishes.
class ProjectionTrampolineActivity : ComponentActivity() {
    private var sessionId: String? = null

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = sessionId
        if (id != null && AgentController.isDesktopSessionAuthorized(id)) {
            val data = result.data
            if (result.resultCode == RESULT_OK && data != null) {
                ContextCompat.startForegroundService(this, ScreenCaptureService.getStartIntent(this, result.resultCode, data, id))
            } else {
                AgentController.cancelDesktopSession(id)
            }
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(EXTRA_SESSION_ID)
        sessionId = id
        if (savedInstanceState != null) return
        if (id == null || !AgentController.isDesktopSessionAuthorized(id) || AgentController.isRemoteDesktopRunning()) {
            finish()
            return
        }
        try {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            captureLauncher.launch(manager.createScreenCaptureIntent())
        } catch (ex: Exception) {
            AgentController.cancelDesktopSession(id)
            finish()
        }
    }

    companion object {
        private const val EXTRA_SESSION_ID = "SESSION_ID"

        fun intent(context: Context, sessionId: String): Intent =
            Intent(context, ProjectionTrampolineActivity::class.java)
                .putExtra(EXTRA_SESSION_ID, sessionId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
