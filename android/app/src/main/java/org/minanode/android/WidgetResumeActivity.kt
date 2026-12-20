package org.minanode.android

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle

/** A direct widget tap opens this private activity. Never starts a stopped node. */
class WidgetResumeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(AppearancePreferences(this).activityTheme())
        super.onCreate(savedInstanceState)
    }

    override fun onPostResume() {
        super.onPostResume()
        val state = NodeState.flow.value
        val requested = intent.getStringExtra(NETWORK)
        val locked = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false
        if (!locked && WidgetResumePolicy.allowed(state.run, state.network, requested)) {
            startService(Intent(this, NodeService::class.java).setAction(NodeService.POWER_RESUME)
                .putExtra(NETWORK, requested))
        }
        // Show the actual current state; stopped producers keep their normal password flow.
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    companion object { const val NETWORK = "widget-resume-network" }
}
