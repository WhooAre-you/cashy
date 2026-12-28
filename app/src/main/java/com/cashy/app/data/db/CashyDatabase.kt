package com.cashy.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.cashy.app.data.model.PersonalExpenseEntity
import com.cashy.app.data.model.SmsArchiveEntity
import com.cashy.app.data.model.TransactionEntity
import com.cashy.app.data.model.WalletEntity

@Database(
    entities = [WalletEntity::class, TransactionEntity::class, SmsArchiveEntity::class, PersonalExpenseEntity::class],
    version = 7,
    exportSchema = false
)
abstract class CashyDatabase : RoomDatabase() {
    abstract fun cashyDao(): CashyDao

    companion object {
        @Volatile
        private var INSTANCE: CashyDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE wallets ADD COLUMN apiKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE wallets ADD COLUMN apiSecret TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN referenceId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE transactions ADD COLUMN awaitingBankConfirm INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS sms_archive (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        smsHash TEXT NOT NULL,
                        sender TEXT NOT NULL,
                        simSubscriptionId INTEGER,
                        walletId INTEGER,
                        walletName TEXT NOT NULL,
                        rawText TEXT NOT NULL,
                        parsedAmount REAL,
                        direction TEXT NOT NULL,
                        counterparty TEXT NOT NULL,
                        referenceId TEXT NOT NULL,
                        parsedBalance REAL,
                        status TEXT NOT NULL,
                        linkedTransactionId INTEGER,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sms_archive_smsHash ON sms_archive(smsHash)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM sms_archive WHERE status = 'IGNORED' AND LOWER(sender) IN ('orange', 'etisalat', 'etisalat eg', 'my etisalat', 'vodafone')")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM sms_archive WHERE LOWER(sender) IN ('orange', 'etisalat', 'etisalat eg', 'my etisalat', 'vodafone', 'we')")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM sms_archive")
                db.execSQL("UPDATE wallets SET senderId = 'Telda,BDC' WHERE senderId = 'Telda'")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS personal_expenses (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        amount REAL NOT NULL,
                        category TEXT NOT NULL,
                        note TEXT NOT NULL,
                        deductedWalletId INTEGER,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): CashyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CashyDatabase::class.java,
                    "cashy.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
