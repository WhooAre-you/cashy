package com.cashy.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.cashy.app.data.model.TransactionEntity
import com.cashy.app.data.model.WalletEntity

@Database(
    entities = [WalletEntity::class, TransactionEntity::class],
    version = 1,
    exportSchema = false
)
abstract class CashyDatabase : RoomDatabase() {
    abstract fun cashyDao(): CashyDao

    companion object {
        @Volatile
        private var INSTANCE: CashyDatabase? = null

        fun getInstance(context: Context): CashyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CashyDatabase::class.java,
                    "cashy.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
