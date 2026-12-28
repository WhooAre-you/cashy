package com.cashy.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.cashy.app.data.model.PersonalExpenseEntity
import com.cashy.app.data.model.SmsArchiveEntity
import com.cashy.app.data.model.TransactionEntity
import com.cashy.app.data.model.WalletEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CashyDao {
    @Query("SELECT * FROM wallets ORDER BY id ASC")
    fun observeWallets(): Flow<List<WalletEntity>>

    @Query("SELECT * FROM wallets")
    suspend fun getAllWalletsOnce(): List<WalletEntity>

    @Query("SELECT * FROM wallets WHERE id = :id LIMIT 1")
    suspend fun getWalletById(id: Long): WalletEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWallet(wallet: WalletEntity): Long

    @Update
    suspend fun updateWallet(wallet: WalletEntity)

    @Delete
    suspend fun deleteWallet(wallet: WalletEntity)

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE awaitingBankConfirm = 1 AND amount = :amount ORDER BY timestamp ASC LIMIT 1")
    suspend fun findOldestAwaitingBankConfirm(amount: Double): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE walletId = :walletId AND amount = :amount AND timestamp >= :sinceMs ORDER BY timestamp DESC LIMIT 1")
    suspend fun findRecentDuplicateCandidate(walletId: Long, amount: Double, sinceMs: Long): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(tx: TransactionEntity): Long

    @Update
    suspend fun updateTransaction(tx: TransactionEntity)

    @Delete
    suspend fun deleteTransaction(tx: TransactionEntity)

    @Query("SELECT * FROM sms_archive ORDER BY timestamp DESC")
    fun observeSmsArchive(): Flow<List<SmsArchiveEntity>>

    @Query("SELECT * FROM sms_archive WHERE smsHash = :hash LIMIT 1")
    suspend fun getSmsByHash(hash: String): SmsArchiveEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSmsArchive(sms: SmsArchiveEntity): Long

    @Update
    suspend fun updateSmsArchive(sms: SmsArchiveEntity)

    @Query("SELECT * FROM personal_expenses ORDER BY timestamp DESC")
    fun observePersonalExpenses(): Flow<List<PersonalExpenseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPersonalExpense(expense: PersonalExpenseEntity): Long

    @Delete
    suspend fun deletePersonalExpense(expense: PersonalExpenseEntity)
}
