package com.cashy.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.cashy.app.data.model.TransactionEntity
import com.cashy.app.data.model.WalletEntity

@Database(
    entities = [WalletEntity::class, TransactionEntity::class],
    version = 2,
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

        fun getInstance(context: Context): CashyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CashyDatabase::class.java,
                    "cashy.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
