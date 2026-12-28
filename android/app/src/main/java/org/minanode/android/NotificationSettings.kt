package org.minanode.android

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun NotificationSettings(enabled: Boolean, leadSeconds: Int, reminderSeconds: Int?, onTiming: (Int, Int?) -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { NotificationPreferences(context) }
    var options by remember { mutableStateOf(prefs.load()) }
    var leadInput by rememberSaveable(leadSeconds) { mutableStateOf(leadSeconds.toString()) }
    var reminderInput by rememberSaveable(reminderSeconds) { mutableStateOf(reminderSeconds?.toString().orEmpty()) }
    var delayInput by rememberSaveable(options.noResultMinutes) { mutableStateOf(options.noResultMinutes.toString()) }
    val lead = leadInput.toIntOrNull()?.takeIf { it in 1..3600 }
    val reminder = reminderInput.toIntOrNull()
    val remindersOn = options.allows(NodeNotification.REMINDERS)
    val reminderValid = !remindersOn || (lead != null && reminder != null && reminder in 1 until lead)
    val delay = delayInput.toIntOrNull()?.takeIf { it in 0..1440 }
    val labels = mapOf(NodeNotification.UPCOMING to R.string.ns_upcoming, NodeNotification.REMINDERS to R.string.ns_reminders,
        NodeNotification.CANONICAL to R.string.ns_canonical, NodeNotification.MATCHING_IN_CHAIN to R.string.ns_matching,
        NodeNotification.ORPHANED to R.string.ns_orphaned,
        NodeNotification.MISSED to R.string.ns_missed, NodeNotification.DISCARDED to R.string.ns_discarded,
        NodeNotification.LOST_TIE to R.string.ns_lost_tie, NodeNotification.NO_RESULT to R.string.ns_no_result)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.ns_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.ns_immediate), style = MaterialTheme.typography.bodySmall)
            NodeNotification.entries.forEach { type ->
                val label = stringResource(requireNotNull(labels[type]))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f))
                    Switch(type in options.enabled, onCheckedChange = { value ->
                        if (type == NodeNotification.REMINDERS && value && reminderSeconds == null && leadSeconds > 1)
                            onTiming(leadSeconds, minOf(20, leadSeconds - 1))
                        options = options.with(type, value)
                        prefs.save(options)
                    }, enabled = enabled && (type != NodeNotification.REMINDERS ||
                        (options.allows(NodeNotification.UPCOMING) && leadSeconds > 1)),
                        modifier = Modifier.semantics { contentDescription = label })
                }
            }
            Text(stringResource(R.string.ns_reminder_dependency), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            OutlinedTextField(leadInput, { leadInput = it }, Modifier.fillMaxWidth(), enabled = enabled && options.allows(NodeNotification.UPCOMING), singleLine = true,
                label = { Text(stringResource(R.string.production_alert_lead)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = lead == null, supportingText = { Text(stringResource(R.string.production_alert_lead_range)) })
            OutlinedTextField(reminderInput, { reminderInput = it }, Modifier.fillMaxWidth(), enabled = enabled && remindersOn, singleLine = true,
                label = { Text(stringResource(R.string.production_alert_reminder)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = !reminderValid, supportingText = { Text(stringResource(R.string.ns_reminder_range)) })
            Button(enabled = enabled && lead != null && reminderValid &&
                (lead != leadSeconds || (remindersOn && reminder != reminderSeconds)), onClick = {
                lead?.let { onTiming(it, if (remindersOn) reminder else reminderSeconds?.takeIf { r -> r in 1 until it }) }
            }) { Text(stringResource(R.string.save)) }
            Text(stringResource(R.string.production_alert_lead_current, leadSeconds), style = MaterialTheme.typography.bodySmall)
            Text(if (remindersOn && reminderSeconds != null) stringResource(R.string.production_alert_reminder_current, reminderSeconds)
                else stringResource(R.string.production_alert_reminder_off), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            OutlinedTextField(delayInput, { delayInput = it }, Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
                label = { Text(stringResource(R.string.ns_delay)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = delay == null, supportingText = { Text(stringResource(R.string.ns_delay_help)) })
            Button(enabled = enabled && delay != null && delay != options.noResultMinutes, onClick = {
                delay?.let { options = options.copy(noResultMinutes = it); prefs.save(options) }
            }) { Text(stringResource(R.string.save)) }
            Text(stringResource(R.string.ns_delay_current, options.noResultMinutes), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.ns_android_help), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }) {
                Text(stringResource(R.string.ns_android_settings))
            }
        }
    }
}
