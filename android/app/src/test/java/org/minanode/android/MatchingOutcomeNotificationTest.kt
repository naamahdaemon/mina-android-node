package org.minanode.android

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33, 36], application = Application::class)
class MatchingOutcomeNotificationTest {
    @Test fun matchingUsesPositiveChannelReplacesFailureAndHonorsItsOwnSwitch() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        for (language in listOf("en", "fr")) {
            val context = WidgetLanguage.context(app, language)
            context.getSharedPreferences("notification-settings", 0).edit().clear().commit()
            val manager = context.getSystemService(NotificationManager::class.java)!!
            manager.cancelAll()
            val alerts = ProductionOutcomeAlerts(context)
            alerts.createChannels()
            val slot = ProductionSlot(42, 1_800_000_000_000L)
            val block = ProducedBlock("", 100, 42, "MatchingInChain", 0, 0, null, null, null, null, null, null)
            alerts.notify("mainnet", OutcomeEvent(slot, ProductionOutcome.DISCARDED, block))
            assertEquals(ProductionOutcomeAlerts.OTHER, manager.activeNotifications.single().notification.channelId)
            alerts.notify("mainnet", OutcomeEvent(slot, ProductionOutcome.MATCHING_IN_CHAIN, block))
            val notification = manager.activeNotifications.single().notification
            assertEquals(ProductionOutcomeAlerts.CANONICAL, notification.channelId)
            assertEquals(context.getString(R.string.outcome_title_matching), notification.extras.getString(Notification.EXTRA_TITLE))
            assertTrue(notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().contains(context.getString(R.string.outcome_matching)))
            assertEquals(0xFF66CFCB.toInt(), notification.color)
            assertEquals("MATCHING_IN_CHAIN", notification.extras.getString(NotificationOptions.TYPE_EXTRA))
            val prefs = NotificationPreferences(context)
            prefs.save(prefs.load().with(NodeNotification.MATCHING_IN_CHAIN, false))
            assertTrue(manager.activeNotifications.isEmpty())
            assertTrue(prefs.load().allows(NodeNotification.CANONICAL))
            alerts.notify("mainnet", OutcomeEvent(slot, ProductionOutcome.MATCHING_IN_CHAIN, block))
            assertTrue(manager.activeNotifications.isEmpty())
        }
    }
}
