package com.cashy.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cashy.app.CashyApp
import com.cashy.app.data.AppSettings
import com.cashy.app.data.model.*
import com.cashy.app.domain.FeeCalculator
import com.cashy.app.domain.SmsInboxScanner
import com.cashy.app.domain.SmsProcessor
import com.cashy.app.sync.CloudSyncService
import com.cashy.app.sync.CryptoSyncService
import kotlinx.coroutines.flow.*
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

    val allWallets: StateFlow<List<WalletEntity>> = dao.observeWallets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTransactions: StateFlow<List<TransactionEntity>> = dao.observeTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val wallets: StateFlow<List<WalletEntity>> = combine(allWallets, settings) { list, cfg ->
        list.filter { it.accountMode == cfg.activeProfile }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<TransactionEntity>> = combine(allTransactions, wallets) { txs, wList ->
        val ids = wList.map { it.id }.toSet()
        txs.filter { it.walletId in ids || (it.toWalletId != null && it.toWalletId in ids) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val smsArchive: StateFlow<List<SmsArchiveEntity>> = dao.observeSmsArchive()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personalExpenses: StateFlow<List<PersonalExpenseEntity>> = dao.observePersonalExpenses()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _syncStatus = MutableStateFlow("")
    val syncStatus: StateFlow<String> = _syncStatus.asStateFlow()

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
                else -> Unit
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

    fun setActiveProfile(mode: AccountMode) = settingsRepo.setActiveProfile(mode)
    fun updateUsdRate(rate: Double) = settingsRepo.updateUsdRate(rate)
    fun updateFeeConfig(ratePercent: Double, minFee: Double) = settingsRepo.updateFeeConfig(ratePercent, minFee)
    fun setForwarderMode(enabled: Boolean) = settingsRepo.setForwarderMode(enabled)
    fun updateCloudSync(url: String, key: String) = settingsRepo.updateCloudSync(url, key)

    fun saveWallet(wallet: WalletEntity) {
        viewModelScope.launch {
            val savedId = if (wallet.id == 0L) {
                dao.insertWallet(wallet.copy(updatedAt = System.currentTimeMillis()))
            } else {
                dao.updateWallet(wallet.copy(updatedAt = System.currentTimeMillis()))
                wallet.id
            }
            if (wallet.type == WalletType.CRYPTO_API && wallet.apiKey.isNotBlank() && wallet.apiSecret.isNotBlank()) {
                val savedWallet = dao.getWalletById(savedId) ?: return@launch
                _syncStatus.value = "جاري سحب رصيد ${savedWallet.name} أوتوماتيك..."
                val idLower = "${savedWallet.senderId} ${savedWallet.name}".lowercase()
                val res = if (idLower.contains("bybit")) {
                    CryptoSyncService.fetchBybitUsd(savedWallet.apiKey, savedWallet.apiSecret)
                } else {
                    CryptoSyncService.fetchBinanceSpotUsd(savedWallet.apiKey, savedWallet.apiSecret)
                }
                res.onSuccess { usd ->
                    dao.updateWallet(savedWallet.copy(balance = usd, updatedAt = System.currentTimeMillis()))
                    _syncStatus.value = "تم سحب رصيد ${savedWallet.name}: $${String.format("%.2f", usd)}"
                }.onFailure { err ->
                    _syncStatus.value = "${savedWallet.name}: ${err.message}"
                }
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
                timestamp = System.currentTimeMillis()
            )
            applyBalanceDelta(tx, sign = 1.0)
            dao.insertTransaction(tx)
        }
    }

    fun toggleBusinessCircle(tx: TransactionEntity) {
        viewModelScope.launch {
            if (tx.settlementStatus == SettlementStatus.SETTLED) {
                dao.updateTransaction(
                    tx.copy(
                        settlementStatus = SettlementStatus.PENDING,
                        withFee = false,
                        feeAmount = 0.0
                    )
                )
            } else {
                val wallet = dao.getWalletById(tx.walletId)
                val cfg = settings.value
                val rate = wallet?.customFeeRate ?: cfg.defaultFeeRate
                val fee = FeeCalculator.calculateNearest5Fee(tx.amount, rate, cfg.minFeeEgp)
                dao.updateTransaction(
                    tx.copy(
                        settlementStatus = SettlementStatus.SETTLED,
                        withFee = true,
                        feeAmount = fee
                    )
                )
            }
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
        val wallet = allWallets.value.find { it.id == tx.walletId }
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
            dao.insertTransaction(
                TransactionEntity(
                    walletId = walletId,
                    type = if (diff > 0) TransactionType.INCOME else TransactionType.EXPENSE,
                    amount = abs(diff),
                    note = "$reason (${wallet.name})",
                    source = TransactionSource.RECONCILE,
                    settlementStatus = SettlementStatus.NONE,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun addPersonalExpense(amount: Double, category: String, note: String, deductWalletId: Long?) {
        if (amount <= 0) return
        viewModelScope.launch {
            dao.insertPersonalExpense(
                PersonalExpenseEntity(
                    amount = amount,
                    category = category,
                    note = note.ifBlank { category },
                    deductedWalletId = deductWalletId,
                    timestamp = System.currentTimeMillis()
                )
            )
            deductWalletId?.let { wId ->
                dao.getWalletById(wId)?.let { w ->
                    dao.updateWallet(w.copy(balance = w.balance - amount, updatedAt = System.currentTimeMillis()))
                }
            }
        }
    }

    fun deletePersonalExpense(expense: PersonalExpenseEntity) {
        viewModelScope.launch {
            expense.deductedWalletId?.let { wId ->
                dao.getWalletById(wId)?.let { w ->
                    dao.updateWallet(w.copy(balance = w.balance + expense.amount, updatedAt = System.currentTimeMillis()))
                }
            }
            dao.deletePersonalExpense(expense)
        }
    }

    fun scanHistoricalSms() {
        viewModelScope.launch {
            _syncStatus.value = "جاري سحب رسائل الـ SMS المالية..."
            val count = SmsInboxScanner.scanHistoricalInbox(app)
            _syncStatus.value = "تم فحص وسحب $count رسالة مالية للأرشيف"
        }
    }

    fun approvePossibleDuplicate(sms: SmsArchiveEntity) {
        viewModelScope.launch {
            SmsProcessor.approvePossibleDuplicate(app, sms)
            _syncStatus.value = "تم اعتماد المعاملة وإضافتها للرصيد"
        }
    }

    fun pullCloudForwardedSms() {
        viewModelScope.launch {
            val cfg = settings.value
            _syncStatus.value = "جاري جلب الرسائل من الموبايل المساعد..."
            CloudSyncService.pullForwardedSms(app, cfg.cloudSyncUrl, cfg.cloudSyncKey)
                .onSuccess { n -> _syncStatus.value = "تمت مزامنة $n رسالة من السحابة" }
                .onFailure { e -> _syncStatus.value = e.message ?: "فشلت المزامنة" }
        }
    }

    fun syncCryptoAndRates() {
        viewModelScope.launch {
            _syncStatus.value = "جاري تحديث سعر الدولار والكريبتو..."
            val msgs = mutableListOf<String>()
            CryptoSyncService.fetchUsdToEgpRate().onSuccess { rate ->
                settingsRepo.updateUsdRate(rate)
                msgs.add("الدولار: ${String.format("%.2f", rate)}ج")
            }

            val cryptoWallets = allWallets.value.filter { it.type == WalletType.CRYPTO_API && it.apiKey.isNotBlank() && it.apiSecret.isNotBlank() }
            for (w in cryptoWallets) {
                val idLower = "${w.senderId} ${w.name}".lowercase()
                val res = if (idLower.contains("bybit")) {
                    CryptoSyncService.fetchBybitUsd(w.apiKey, w.apiSecret)
                } else {
                    CryptoSyncService.fetchBinanceSpotUsd(w.apiKey, w.apiSecret)
                }
                res.onSuccess { usd ->
                    dao.updateWallet(w.copy(balance = usd, updatedAt = System.currentTimeMillis()))
                    msgs.add("${w.name}: $${String.format("%.2f", usd)}")
                }.onFailure { err ->
                    msgs.add("${w.name}: ${err.message}")
                }
            }
            _syncStatus.value = if (msgs.isEmpty()) "تم تحديث سعر الصرف" else msgs.joinToString(" • ")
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
