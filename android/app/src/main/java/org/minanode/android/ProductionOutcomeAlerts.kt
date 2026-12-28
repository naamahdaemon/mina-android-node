package org.minanode.android

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

object OutcomeStateCodec {
    fun encode(state: OutcomeState): String = JSONObject().put("version", 1).put("initialized", state.initialized)
        .put("watches", JSONArray().also { a -> state.watches.forEach { w -> a.put(JSONObject()
            .put("slot", w.slot.slot).put("time", w.slot.timeMs).put("progress", w.progressMs).put("lastOutcome", w.lastOutcome?.name)
            .put("sent", JSONArray(w.sent.sortedBy { it.name }.map { it.name }))) } }).toString()
    fun decode(text: String?): OutcomeState = runCatching {
        require(text != null && text.length <= 524_288)
        val root = JSONObject(text); require(root.getInt("version") == 1)
        val array = root.getJSONArray("watches"); require(array.length() <= ProductionOutcomePolicy.MAX_WATCHES)
        OutcomeState(root.getBoolean("initialized"), (0 until array.length()).map { i ->
            val w = array.getJSONObject(i)
            val sent = w.getJSONArray("sent")
            OutcomeWatch(ProductionSlot(w.getLong("slot"), w.getLong("time")),
                (0 until sent.length()).mapNotNull { runCatching { ProductionOutcome.valueOf(sent.getString(it)) }.getOrNull() }.toSet(),
                w.optLong("progress", -1).takeIf { it > 0 },
                runCatching { ProductionOutcome.valueOf(w.optString("lastOutcome")) }.getOrNull())
        })
    }.getOrElse { OutcomeState() }
}

class ProductionOutcomeAlerts(private val context: Context) {
    private val prefs = context.getSharedPreferences("production-outcome-alerts", Context.MODE_PRIVATE)
    private val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
    private val states = mutableMapOf<String, OutcomeState>()
    fun createChannels() {
        listOf(CANONICAL to R.string.outcome_channel_canonical, OTHER to R.string.outcome_channel_other).forEach { (id, name) ->
            manager.createNotificationChannel(NotificationChannel(id, context.getString(name), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.outcome_help)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            })
        }
    }
    fun check(network: String, status: ChainStatus, monitor: MonitorState, now: Long = System.currentTimeMillis()) {
        require(network in listOf("mainnet", "devnet"))
        val previous = states.getOrPut(network) { OutcomeStateCodec.decode(prefs.getString("state:$network", null)) }
        val reduced = ProductionOutcomePolicy.reduce(previous, monitor.upcomingSlots, monitor.blocks, now,
            status.phase.split(" · ").firstOrNull() == "Synced", status.bestTipTimestampMs,
            NotificationPreferences(context).load().noResultMinutes * 60_000L)
        if (previous != reduced.state) {
            // Persist first for at-most-once alerts across process restarts. Disabled channels do not accumulate a backlog.
            if (!prefs.edit().putString("state:$network", OutcomeStateCodec.encode(reduced.state)).commit()) return
            states[network] = reduced.state
        }
        reduced.events.forEach { event -> runCatching { notify(network, event) } }
    }
    internal fun notify(network: String, event: OutcomeEvent) {
        val inChain = event.outcome.inChain
        val channel = if (inChain) CANONICAL else OTHER
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ||
            !manager.areNotificationsEnabled()) return
        val tag = "mina-outcome:$network:${event.slot.slot}:${event.slot.timeMs}"
        // A canonical or matching chain observation replaces an earlier warning for the same slot.
        manager.cancel(tag, ID)
        if (!NotificationPreferences(context).load().allows(event.outcome)) return
        if (manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val title = context.getString(when (event.outcome) {
            ProductionOutcome.CANONICAL -> R.string.outcome_title_canonical
            ProductionOutcome.MATCHING_IN_CHAIN -> R.string.outcome_title_matching
            ProductionOutcome.NO_RESULT -> R.string.outcome_title_unknown
            else -> R.string.outcome_title_other
        })
        val label = context.getString(when (event.outcome) {
            ProductionOutcome.CANONICAL -> R.string.outcome_canonical
            ProductionOutcome.MATCHING_IN_CHAIN -> R.string.outcome_matching
            ProductionOutcome.ORPHANED -> R.string.outcome_orphaned
            ProductionOutcome.MISSED -> R.string.block_missed
            ProductionOutcome.DISCARDED -> R.string.block_discarded
            ProductionOutcome.LOST_TIE -> R.string.outcome_lost_tie
            ProductionOutcome.NO_RESULT -> R.string.outcome_no_result
        })
        val body = context.getString(R.string.outcome_body, network, event.slot.slot, label) +
            (event.block?.height?.let { "\n" + context.getString(R.string.outcome_height, it) } ?: "") +
            (if (event.outcome == ProductionOutcome.DISCARDED) reason(event.block?.discardReason) else "")
        val open = PendingIntent.getActivity(context, 703, ProductionWidgets.monitor(context),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val public = NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_node)
            .setContentTitle(context.getString(R.string.outcome_public_title)).setContentText(context.getString(R.string.outcome_public_body)).build()
        val notification = NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_node)
            .addExtras(android.os.Bundle().apply { putString(NotificationOptions.TYPE_EXTRA, event.outcome.name) })
            .setContentTitle(title).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(false)
            .setColor(when (event.outcome) {
                ProductionOutcome.CANONICAL -> 0xFF53D9BC.toInt()
                ProductionOutcome.MATCHING_IN_CHAIN -> 0xFF66CFCB.toInt()
                else -> 0xFFFFB4AB.toInt()
            })
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(public).setTimeoutAfter(86_400_000).build()
        manager.notify(tag, ID, notification)
    }
    private fun reason(value: String?): String {
        val id = when (value) {
            "BestTipStakingLedgerDifferent" -> R.string.outcome_reason_ledger
            "BestTipGlobalSlotHigher" -> R.string.outcome_reason_slot
            "BestTipSuperior" -> R.string.outcome_reason_superior
            "ProofVerificationFailed" -> R.string.outcome_reason_verification
            "ProofGenerationFailed" -> R.string.outcome_reason_proof
            "WonSlotExpired" -> R.string.outcome_reason_expired
            "EpochDataChanged" -> R.string.outcome_reason_epoch
            else -> return ""
        }
        return "\n" + context.getString(id)
    }
    companion object {
        const val CANONICAL = "mina-production-canonical"
        const val OTHER = "mina-production-outcomes"
        private const val ID = 3
    }
}
