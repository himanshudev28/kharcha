package com.kharcha.app.capture

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.app.Notification
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.kharcha.app.KharchaApp
import com.kharcha.app.data.IncomingSms
import com.kharcha.app.parse.BankRegistry
import com.kharcha.app.parse.NotificationParser
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Live SMS capture. Runs only when an SMS arrives (no background service, no polling).
 * Multipart messages are joined per sender before parsing.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }.getOrNull() ?: return
        val messages = parts.filterNotNull()
            .groupBy { it.originatingAddress.orEmpty() }
            .filterKeys { BankRegistry.isBusinessSender(it) }
            .map { (sender, list) ->
                IncomingSms(sender, list.joinToString("") { it.messageBody.orEmpty() }, System.currentTimeMillis(), list.minOf { it.timestampMillis })
            }
        if (messages.isEmpty()) return
        val pending = goAsync()
        val repo = runCatching { (context.applicationContext as KharchaApp).container.repository }.getOrNull() ?: return
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                withTimeoutOrNull(8_000) { messages.forEach { runCatching { repo.ingestSms(it, live = true) } } }
            } catch (_: Throwable) {
                // Never crash the process from a broadcast; the inbox sync will pick the message up later.
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * Captures payment confirmations from UPI and bank apps (catches payments with no SMS).
 * Every other app's notification is rejected with a single map lookup, so the cost is negligible.
 */
class PaymentNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, _ -> })

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (!NotificationParser.isSupported(pkg)) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()
        val repo = runCatching { (applicationContext as KharchaApp).container.repository }.getOrNull() ?: return
        val time = sbn.postTime
        scope.launch { runCatching { repo.ingestNotification(pkg, title, text, time) } }
    }

    override fun onListenerDisconnected() {
        // Some OEM battery managers unbind listeners; ask the system to reconnect us.
        requestRebind(ComponentName(this, PaymentNotificationListener::class.java))
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val flat = android.provider.Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(context, PaymentNotificationListener::class.java)
            return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        /** Nudge a rebind after the app process was killed by an aggressive battery manager. */
        fun ensureBound(context: Context) {
            if (isEnabled(context)) runCatching { requestRebind(ComponentName(context, PaymentNotificationListener::class.java)) }
        }
    }
}
