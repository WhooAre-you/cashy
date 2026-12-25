package com.cashy.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cashy.app.CashyApp
import com.cashy.app.data.AppSettings
import com.cashy.app.data.model.AccountMode
import com.cashy.app.data.model.SettlementStatus
import com.cashy.app.data.model.TransactionEntity
import com.cashy.app.data.model.TransactionSource
import com.cashy.app.data.model.TransactionType
import com.cashy.app.data.model.WalletEntity
import com.cashy.app.data.model.WalletType
import com.cashy.app.domain.FeeCalculator
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.abs

data class DashboardSummary(
    val totalEgp: Double = 0.0,
    val totalUsd: Double = 0.0,
    val monthIncome: Double = 0.0,
    val monthExpense: Double = 0.0,
    val pendingBusinessTotal: Double = 0.0,
    val totalFeesEarned: Double = 0.0,
    val pendingCount: Int = 0
)

class CashyViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as CashyApp
    private val dao = app.database.cashyDao()
    private val settingsRepo = app.settingsRepository

    val settings: StateFlow<AppSettings> = settingsRepo.settings

    val wallets: StateFlow<List<WalletEntity>> = dao.observeWallets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<TransactionEntity>> = dao.observeTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val summary: StateFlow<DashboardSummary> = combine(wallets, transactions, settings) { wList, tList, cfg ->
        val rate = cfg.usdToEgpRate
        var totalEgp = 0.0
        wList.forEach { w ->
            totalEgp += if (w.currency == "USD") w.balance * rate else w.balance
        }

        var inc = 0.0
        var exp = 0.0
        var pendingTotal = 0.0
        var pendingCount = 0
        var feesEarned = 0.0

        tList.forEach { t ->
            when (t.type) {
                TransactionType.INCOME -> inc += t.amount
                TransactionType.EXPENSE -> exp += t.amount
                TransactionType.RECONCILE -> { /* tracked via note/wallet */ }
                TransactionType.TRANSFER -> { /* neutral */ }
            }
            if (t.settlementStatus == SettlementStatus.PENDING) {
                pendingTotal += t.amount
                pendingCount++
            }
            if (t.settlementStatus == SettlementStatus.SETTLED && t.withFee) {
                feesEarned += t.feeAmount
            }
        }

        DashboardSummary(
            totalEgp = totalEgp,
            totalUsd = if (rate > 0) totalEgp / rate else 0.0,
            monthIncome = inc,
            monthExpense = exp,
            pendingBusinessTotal = pendingTotal,
            totalFeesEarned = feesEarned,
            pendingCount = pendingCount
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardSummary())

    fun updateUsdRate(rate: Double) = settingsRepo.updateUsdRate(rate)
    fun updateFeeConfig(ratePercent: Double, minFee: Double) = settingsRepo.updateFeeConfig(ratePercent, minFee)
    fun setForwarderMode(enabled: Boolean) = settingsRepo.setForwarderMode(enabled)

    fun saveWallet(wallet: WalletEntity) {
        viewModelScope.launch {
            if (wallet.id == 0L) {
                dao.insertWallet(wallet.copy(updatedAt = System.currentTimeMillis()))
            } else {
                dao.updateWallet(wallet.copy(updatedAt = System.currentTimeMillis()))
            }
        }
    }

    fun deleteWallet(wallet: WalletEntity) {
        viewModelScope.launch { dao.deleteWallet(wallet) }
    }

    fun addTransaction(
        walletId: Long,
        toWalletId: Long?,
        type: TransactionType,
        amount: Double,
        note: String,
        counterparty: String
    ) {
        if (amount <= 0) return
        viewModelScope.launch {
            val wallet = dao.getWalletById(walletId) ?: return@launch
            val isBusinessIncome = wallet.accountMode == AccountMode.BUSINESS && type == TransactionType.INCOME
            val tx = TransactionEntity(
                walletId = walletId,
                toWalletId = if (type == TransactionType.TRANSFER) toWalletId else null,
                type = type,
                amount = amount,
                note = note.ifBlank { type.labelAr },
                counterparty = counterparty,
                source = TransactionSource.MANUAL,
                settlementStatus = if (isBusinessIncome) SettlementStatus.PENDING else SettlementStatus.NONE,
                withFee = false,
                feeAmount = 0.0,
                timestamp = System.currentTimeMillis()
            )
            applyBalanceDelta(tx, sign = 1.0)
            dao.insertTransaction(tx)
        }
    }

    fun settleTransaction(tx: TransactionEntity, withFee: Boolean) {
        viewModelScope.launch {
            val wallet = dao.getWalletById(tx.walletId)
            val cfg = settings.value
            val rate = wallet?.customFeeRate ?: cfg.defaultFeeRate
            val fee = if (withFee) FeeCalculator.calculateNearest5Fee(tx.amount, rate, cfg.minFeeEgp) else 0.0
            dao.updateTransaction(
                tx.copy(
                    settlementStatus = SettlementStatus.SETTLED,
                    withFee = withFee,
                    feeAmount = fee
                )
            )
        }
    }

    fun calculateSuggestedFee(tx: TransactionEntity): Double {
        val wallet = wallets.value.find { it.id == tx.walletId }
        val cfg = settings.value
        val rate = wallet?.customFeeRate ?: cfg.defaultFeeRate
        return FeeCalculator.calculateNearest5Fee(tx.amount, rate, cfg.minFeeEgp)
    }

    fun updateTransactionFull(oldTx: TransactionEntity, newTx: TransactionEntity) {
        viewModelScope.launch {
            applyBalanceDelta(oldTx, sign = -1.0)
            applyBalanceDelta(newTx, sign = 1.0)
            dao.updateTransaction(newTx)
        }
    }

    fun deleteTransaction(tx: TransactionEntity) {
        viewModelScope.launch {
            applyBalanceDelta(tx, sign = -1.0)
            dao.deleteTransaction(tx)
        }
    }

    fun reconcileWallet(walletId: Long, actualBalance: Double, reason: String) {
        viewModelScope.launch {
            val wallet = dao.getWalletById(walletId) ?: return@launch
            val diff = actualBalance - wallet.balance
            if (diff == 0.0) return@launch
            dao.updateWallet(wallet.copy(balance = actualBalance, updatedAt = System.currentTimeMillis()))
            val tx = TransactionEntity(
                walletId = walletId,
                type = if (diff > 0) TransactionType.INCOME else TransactionType.EXPENSE,
                amount = abs(diff),
                note = "$reason (${wallet.name})",
                source = TransactionSource.RECONCILE,
                settlementStatus = SettlementStatus.NONE,
                timestamp = System.currentTimeMillis()
            )
            dao.insertTransaction(tx)
        }
    }

    private suspend fun applyBalanceDelta(tx: TransactionEntity, sign: Double) {
        val wFrom = dao.getWalletById(tx.walletId) ?: return
        when (tx.type) {
            TransactionType.INCOME -> {
                dao.updateWallet(wFrom.copy(balance = wFrom.balance + sign * tx.amount, updatedAt = System.currentTimeMillis()))
            }
            TransactionType.EXPENSE -> {
                dao.updateWallet(wFrom.copy(balance = wFrom.balance - sign * tx.amount, updatedAt = System.currentTimeMillis()))
            }
            TransactionType.TRANSFER -> {
                dao.updateWallet(wFrom.copy(balance = wFrom.balance - sign * tx.amount, updatedAt = System.currentTimeMillis()))
                tx.toWalletId?.let { toId ->
                    dao.getWalletById(toId)?.let { wTo ->
                        dao.updateWallet(wTo.copy(balance = wTo.balance + sign * tx.amount, updatedAt = System.currentTimeMillis()))
                    }
                }
            }
            TransactionType.RECONCILE -> Unit
        }
    }
}
