package com.kharcha.app.util

import android.content.Context
import android.net.Uri
import com.kharcha.app.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Writes all transactions to a user-chosen file via the Storage Access Framework (no storage permission). */
object CsvExport {
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    /** Returns how many rows were written; throws if the file can't be written. */
    suspend fun write(context: Context, c: AppContainer, uri: Uri): Int = withContext(Dispatchers.IO) {
        val rows = c.db.txn().allSince(0)
        // "wt" empties an existing file first, so a shorter export can't leave old rows at the end.
        val out = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: context.contentResolver.openOutputStream(uri) ?: throw java.io.IOException("Couldn't open the file")
        out.bufferedWriter().use { w ->
            w.write("\uFEFFdate,type,amount,category,merchant,account,channel,source,counted,note,upi_id,reference\n")
            rows.forEach { t ->
                val date = Instant.ofEpochMilli(t.timestamp).atZone(Months.zone).format(fmt)
                val amount = String.format(java.util.Locale.ROOT, "%.2f", t.amountPaise / 100.0)
                w.write(
                    listOf(
                        date, t.type.name.lowercase(), amount, t.categoryEnum.label, t.merchant, t.accountLabel, t.channel.label,
                        t.sourceApp ?: t.source.name.lowercase(), if (t.counted) "yes" else "no", t.note, t.vpa, t.refNo,
                    ).joinToString(",") { esc(it) } + "\n",
                )
            }
        }
        rows.size
    }

    private fun esc(v: String?): String {
        if (v == null) return ""
        // Neutralise spreadsheet formula injection from merchant names.
        val s = if (v.firstOrNull() in setOf('=', '+', '-', '@')) "'$v" else v
        return if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }
}
