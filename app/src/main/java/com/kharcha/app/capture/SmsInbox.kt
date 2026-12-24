package com.kharcha.app.capture

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.kharcha.app.data.IncomingSms
import com.kharcha.app.parse.BankRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads the SMS inbox through the content provider. Personal (phone-number) senders are dropped at the cursor. */
object SmsInbox {

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    suspend fun readSince(context: Context, sinceMillis: Long): List<IncomingSms> = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) return@withContext emptyList()
        val out = ArrayList<IncomingSms>(512)
        val projection = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.DATE_SENT)
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            projection,
            "${Telephony.Sms.DATE} > ?",
            arrayOf(sinceMillis.toString()),
            "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            val a = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val b = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val d = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            val ds = c.getColumnIndex(Telephony.Sms.DATE_SENT)
            while (c.moveToNext()) {
                val sender = c.getString(a) ?: continue
                if (!BankRegistry.isBusinessSender(sender)) continue
                val body = c.getString(b) ?: continue
                out.add(IncomingSms(sender, body, c.getLong(d), if (ds >= 0) c.getLong(ds) else 0L))
            }
        }
        out
    }
}
