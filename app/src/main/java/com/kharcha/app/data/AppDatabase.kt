package com.kharcha.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.kharcha.app.domain.Channel
import com.kharcha.app.domain.Source
import com.kharcha.app.domain.TxnType

class Converters {
    @TypeConverter fun type(v: TxnType): String = v.name
    @TypeConverter fun type(v: String): TxnType = TxnType.valueOf(v)
    @TypeConverter fun channel(v: Channel): String = v.name
    @TypeConverter fun channel(v: String): Channel = runCatching { Channel.valueOf(v) }.getOrDefault(Channel.OTHER)
    @TypeConverter fun source(v: Source): String = v.name
    @TypeConverter fun source(v: String): Source = runCatching { Source.valueOf(v) }.getOrDefault(Source.MANUAL)
}

@Database(
    entities = [TxnEntity::class, ReviewEntity::class, MerchantRuleEntity::class, BudgetEntity::class, IgnoredKeyEntity::class],
    // Bump only with a Migration; SchemaMigrationGuardTest enforces it.
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun txn(): TxnDao
    abstract fun review(): ReviewDao
    abstract fun rules(): RuleDao
    abstract fun budgets(): BudgetDao
    abstract fun ignored(): IgnoredDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "kharcha.db")
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_1_2)
                .build()

        /** v2: payees can be named once ("Sharma Kirana" for a Paytm QR) and the name is remembered. */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Guard: a pre-release build may already have created the column.
                val has = db.query("PRAGMA table_info(merchant_rule)").use { c ->
                    val i = c.getColumnIndex("name")
                    generateSequence { if (c.moveToNext()) c.getString(i) else null }.any { it == "displayName" }
                }
                if (!has) db.execSQL("ALTER TABLE merchant_rule ADD COLUMN displayName TEXT")
            }
        }
    }
}
