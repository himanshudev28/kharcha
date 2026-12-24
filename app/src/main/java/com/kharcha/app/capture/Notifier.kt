package com.kharcha.app.capture

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kharcha.app.MainActivity
import com.kharcha.app.R
import com.kharcha.app.data.Alerts
import com.kharcha.app.data.Prefs
import com.kharcha.app.data.TxnEntity
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Money
import com.kharcha.app.domain.TxnType

class Notifier(private val context: Context, private val prefs: Prefs) : Alerts {

    init {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH_TXN, "New transactions", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "A quiet note each time a payment is recorded"
                },
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_BUDGET, "Budget alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When you reach 80% or 100% of a budget"
                },
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_UPDATE, "App updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When a new version of Kharcha is available"
                },
            )
        }
    }

    private fun allowed() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun open(txnId: Long?): PendingIntent = PendingIntent.getActivity(
        context, (txnId ?: 0L).toInt(),
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            txnId?.let { putExtra(MainActivity.EXTRA_TXN, it) }
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** What shows on a locked screen: no amount, no merchant. */
    private fun publicVersion(channel: String, title: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_stat_kharcha)
        .setContentTitle(title)
        .setContentText("Open Kharcha to see details")
        .build()

    override suspend fun newTransaction(t: TxnEntity) {
        if (!allowed()) return
        val enabled = runCatching { prefs.current().txnAlerts }.getOrDefault(true)
        if (!enabled) return
        val amount = Money.format(t.amountPaise, smartDecimals = true)
        val who = t.merchant ?: t.accountLabel ?: "your account"
        val title = if (t.type == TxnType.DEBIT) "$amount spent · $who" else "$amount received · $who"
        val text = listOfNotNull(t.categoryEnum.label, t.accountLabel, t.sourceApp?.let { "via $it" }).joinToString(" · ") +
            " — tap to change"
        val n = NotificationCompat.Builder(context, CH_TXN)
            .setSmallIcon(R.drawable.ic_stat_kharcha)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open(t.id))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(CH_TXN, "New transaction recorded"))
            .setAutoCancel(true)
            .setGroup("txn")
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) return
        runCatching { NotificationManagerCompat.from(context).notify(t.id.toInt(), n) }
    }

    override fun budget(category: Category?, percent: Int, spentPaise: Long, limitPaise: Long) {
        if (!allowed()) return
        val name = category?.label ?: "Monthly budget"
        val title = if (percent >= 100) "$name: budget used up" else "$name: $percent% used"
        val left = limitPaise - spentPaise
        val text = if (left >= 0) "${Money.format(left)} left of ${Money.format(limitPaise)} this month"
        else "${Money.format(-left)} over the ${Money.format(limitPaise)} budget"
        val n = NotificationCompat.Builder(context, CH_BUDGET)
            .setSmallIcon(R.drawable.ic_stat_kharcha)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open(null))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(CH_BUDGET, "Budget update"))
            .setAutoCancel(true)
            .build()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) return
        runCatching { NotificationManagerCompat.from(context).notify(("b" + (category?.name ?: "total")).hashCode(), n) }
    }

    /** Returns true if the notification was posted. */
    fun updateAvailable(version: String): Boolean {
        if (!allowed()) return false
        val tap = PendingIntent.getActivity(
            context, -2,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_UPDATES, true)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CH_UPDATE)
            .setSmallIcon(R.drawable.ic_stat_kharcha)
            .setContentTitle("Kharcha $version is available")
            .setContentText("Tap to see what's new and update")
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) return false
        return runCatching { NotificationManagerCompat.from(context).notify("update".hashCode(), n) }.isSuccess
    }

    /** The download finished in the background: tapping opens Android's own install prompt. */
    fun updateReady(confirm: Intent) {
        if (!allowed()) return
        val tap = PendingIntent.getActivity(context, -3, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CH_UPDATE)
            .setSmallIcon(R.drawable.ic_stat_kharcha)
            .setContentTitle("Update ready to install")
            .setContentText("Tap to finish updating Kharcha")
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) return
        runCatching { NotificationManagerCompat.from(context).notify(ID_UPDATE_READY, n) }
    }

    fun cancelUpdateReady() = NotificationManagerCompat.from(context).cancel(ID_UPDATE_READY)

    companion object {
        private const val ID_UPDATE_READY = 0x55504454
        const val CH_UPDATE = "update"
        const val CH_TXN = "txn"
        const val CH_BUDGET = "budget"
    }
}
