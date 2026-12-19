package org.minanode.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Explicit user action only; never resumes or starts a node to resolve a canonical hash. */
class WidgetExplorerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MinaTheme(AppearancePreferences(this).dark()) { Text(getString(R.string.pw_loading)) } }
        val network = intent.getStringExtra("network")
        val slot = intent.getLongExtra("slot", -1)
        val data = NodeWidgets.snapshot(this)
        val block = ProductionWidgetSnapshot.blocks(data).firstOrNull { it.slot == slot }
        lifecycleScope.launch {
            val result = runCatching {
                require(network in listOf("mainnet", "devnet") && data.optString("network") == network && block != null)
                val hash = when (ProductionWidgetPolicy.target(block)) {
                    WidgetExplorerTarget.LOCAL -> block.hash
                    WidgetExplorerTarget.CANONICAL -> {
                        val current = NodeState.flow.value
                        require(current.network == network && current.run == RunPhase.RUNNING && current.apiAvailable)
                        withContext(Dispatchers.IO) { NodeApi.bestChainHash(requireNotNull(block.height), requireNotNull(network)) }
                    }
                    else -> error("No explorer target")
                }
                requireNotNull(ExplorerLink.url(AppearancePreferences(this@WidgetExplorerActivity).explorer(), requireNotNull(network), hash))
            }
            result.onSuccess { url ->
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure { fallback() }
            }.onFailure { if (it is CancellationException) throw it else fallback() }
            finish()
        }
    }
    private fun fallback() {
        Toast.makeText(this, R.string.canonical_lookup_failed, Toast.LENGTH_LONG).show()
        startActivity(ProductionWidgets.monitor(this))
    }
}
