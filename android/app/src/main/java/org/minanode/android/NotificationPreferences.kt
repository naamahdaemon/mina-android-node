package org.minanode.android

import android.app.NotificationManager
import android.content.Context

enum class NodeNotification { UPCOMING, REMINDERS, CANONICAL, ORPHANED, MISSED, DISCARDED, LOST_TIE, NO_RESULT }

data class NotificationOptions(
    val enabled: Set<NodeNotification> = NodeNotification.entries.filter { it != NodeNotification.REMINDERS }.toSet(),
    val noResultMinutes: Int = 5,
) {
    init { require(noResultMinutes in 0..1440) }
    fun allows(type: NodeNotification) = type in enabled && (type != NodeNotification.REMINDERS || NodeNotification.UPCOMING in enabled)
    fun allows(outcome: ProductionOutcome) = allows(NodeNotification.valueOf(outcome.name))
    fun with(type: NodeNotification, value: Boolean) = copy(enabled = if (value) enabled + type else enabled - type)
    companion object { const val TYPE_EXTRA = "mina-notification-type" }
}

class NotificationPreferences(private val context: Context) {
    private val prefs = context.getSharedPreferences("notification-settings", Context.MODE_PRIVATE)
    fun load(): NotificationOptions {
        val existingReminders = AppearancePreferences(context).productionAlertReminderSeconds() != null
        return NotificationOptions(NodeNotification.entries.filter { type ->
            prefs.getBoolean("enabled:${type.name}", type != NodeNotification.REMINDERS || existingReminders)
        }.toSet(), prefs.getInt("no-result-minutes", 5).takeIf { it in 0..1440 } ?: 5)
    }
    fun save(options: NotificationOptions) {
        prefs.edit().also { editor ->
            NodeNotification.entries.forEach { editor.putBoolean("enabled:${it.name}", it in options.enabled) }
            editor.putInt("no-result-minutes", options.noResultMinutes)
        }.apply()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.activeNotifications.forEach { active ->
            val type = runCatching { NodeNotification.valueOf(active.notification.extras?.getString(NotificationOptions.TYPE_EXTRA).orEmpty()) }.getOrNull()
                ?: if (active.notification.channelId == ProductionOutcomeAlerts.CANONICAL) NodeNotification.CANONICAL else null
            val blocked = (type != null && !options.allows(type)) ||
                (active.notification.channelId == ProductionAlerts.CHANNEL && !options.allows(NodeNotification.UPCOMING)) ||
                (type == null && active.notification.channelId == ProductionOutcomeAlerts.OTHER &&
                    ProductionOutcome.entries.filter { it != ProductionOutcome.CANONICAL }.any { !options.allows(it) }) ||
                (type == null && active.notification.channelId == ProductionAlerts.CHANNEL && !options.allows(NodeNotification.REMINDERS))
            if (blocked) manager.cancel(active.tag, active.id)
        }
    }
}
