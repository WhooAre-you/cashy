package com.cashy.app.domain

import android.content.Context
import com.cashy.app.data.db.CashyDatabase
import com.cashy.app.data.model.*

object SmsProcessor {

    suspend fun processIncoming(
        context: Context,
        sender: String,
        rawText: String,
        timestampMs: Long,
        simSubscriptionId: Int?,
        source: TransactionSource,
        applyToBalance: Boolean = true
    ) {
        val dao = CashyDatabase.getInstance(context).cashyDao()
        val hash = TransactionParser.computeHash(sender, rawText, timestampMs)
        if (dao.getSmsByHash(hash) != null) return

        val parsed = TransactionParser.parse(sender, rawText)
        if (!parsed.isFinancial || parsed.amount == null) return

        val wallets = dao.getAllWalletsOnce()
        val matchedWallet = matchWallet(wallets, sender, simSubscriptionId, parsed.last4Digits)

        // 0) Balance Inquiry SMS (e.g. *9*13# Vodafone Cash): reconcile difference only, never subtract full balance
        if (parsed.isBalanceInquiry) {
            var linkedId: Long? = null
            if (applyToBalance && matchedWallet != null && parsed.parsedBalance != null) {
                val diff = parsed.parsedBalance - matchedWallet.balance
                if (kotlin.math.abs(diff) >= 0.01) {
                    dao.updateWallet(matchedWallet.copy(balance = parsed.parsedBalance, updatedAt = System.currentTimeMillis()))
                    linkedId = dao.insertTransaction(
                        TransactionEntity(
                            walletId = matchedWallet.id,
                            type = TransactionType.RECONCILE,
                            amount = kotlin.math.abs(diff),
                            note = if (diff < 0) "تسوية استعلام رصيد (ناقص)" else "تسوية استعلام رصيد (زيادة)",
                            source = source,
                            settlementStatus = SettlementStatus.NONE,
                            timestamp = timestampMs
                        )
                    )
                }
            }
            dao.insertSmsArchive(
                SmsArchiveEntity(
                    smsHash = hash,
                    sender = sender,
                    simSubscriptionId = simSubscriptionId,
                    walletId = matchedWallet?.id,
                    walletName = matchedWallet?.name ?: sender,
                    rawText = rawText,
                    parsedAmount = parsed.parsedBalance ?: parsed.amount,
                    direction = SmsDirection.UNKNOWN,
                    counterparty = "استعلام رصيد",
                    referenceId = parsed.referenceId,
                    parsedBalance = parsed.parsedBalance,
                    status = if (applyToBalance && matchedWallet != null) SmsProcessStatus.APPLIED else SmsProcessStatus.IGNORED,
                    linkedTransactionId = linkedId,
                    timestamp = timestampMs
                )
            )
            return
        }

        // 1) If Bank SMS arrives, check FIFO queue for an InstaPay notification awaiting bank confirmation
        val isBankSms = source == TransactionSource.SMS && matchedWallet?.type == WalletType.BANK_CARD
        if (isBankSms && applyToBalance) {
            val pendingInstaPay = dao.findOldestAwaitingBankConfirm(parsed.amount)
            if (pendingInstaPay != null) {
                val updatedTx = pendingInstaPay.copy(
                    walletId = matchedWallet!!.id,
                    awaitingBankConfirm = false,
                    referenceId = parsed.referenceId.ifBlank { pendingInstaPay.referenceId },
                    settlementStatus = if (matchedWallet.accountMode == AccountMode.BUSINESS && pendingInstaPay.type == TransactionType.INCOME) {
                        SettlementStatus.PENDING
                    } else {
                        pendingInstaPay.settlementStatus
                    }
                )
                dao.updateTransaction(updatedTx)

                // Reconcile balance cleanly using parsedBalance if present, else delta
                val newBal = parsed.parsedBalance ?: if (parsed.direction == SmsDirection.IN) {
                    matchedWallet.balance + parsed.amount
                } else {
                    matchedWallet.balance - parsed.amount
                }
                dao.updateWallet(matchedWallet.copy(balance = newBal, updatedAt = System.currentTimeMillis()))

                dao.insertSmsArchive(
                    SmsArchiveEntity(
                        smsHash = hash,
                        sender = sender,
                        simSubscriptionId = simSubscriptionId,
                        walletId = matchedWallet.id,
                        walletName = matchedWallet.name,
                        rawText = rawText,
                        parsedAmount = parsed.amount,
                        direction = parsed.direction,
                        counterparty = pendingInstaPay.counterparty.ifBlank { parsed.counterparty },
                        referenceId = parsed.referenceId,
                        parsedBalance = parsed.parsedBalance,
                        status = SmsProcessStatus.APPLIED,
                        linkedTransactionId = updatedTx.id,
                        timestamp = timestampMs
                    )
                )
                return
            }
        }

        // 2) Duplicate check for same wallet + amount within 3 minutes when no unique refId/balance proof
        if (applyToBalance && matchedWallet != null) {
            val recent = dao.findRecentDuplicateCandidate(
                walletId = matchedWallet.id,
                amount = parsed.amount,
                sinceMs = timestampMs - 180_000L
            )
            val hasDistinctProof = parsed.referenceId.isNotBlank() && recent?.referenceId?.isNotBlank() == true && parsed.referenceId != recent.referenceId
            val hasBalanceProof = parsed.parsedBalance != null && parsed.parsedBalance != matchedWallet.balance
            if (recent != null && !hasDistinctProof && !hasBalanceProof) {
                dao.insertSmsArchive(
                    SmsArchiveEntity(
                        smsHash = hash,
                        sender = sender,
                        simSubscriptionId = simSubscriptionId,
                        walletId = matchedWallet.id,
                        walletName = matchedWallet.name,
                        rawText = rawText,
                        parsedAmount = parsed.amount,
                        direction = parsed.direction,
                        counterparty = parsed.counterparty,
                        referenceId = parsed.referenceId,
                        parsedBalance = parsed.parsedBalance,
                        status = SmsProcessStatus.POSSIBLE_DUPLICATE,
                        timestamp = timestampMs
                    )
                )
                return
            }
        }

        var linkedTxId: Long? = null
        if (applyToBalance && matchedWallet != null && parsed.direction != SmsDirection.UNKNOWN) {
            val cashWallet = if (parsed.isAtmWithdrawal) wallets.firstOrNull { it.type == WalletType.CASH } else null
            val isAtmTransfer = parsed.isAtmWithdrawal && cashWallet != null && cashWallet.id != matchedWallet.id
            val txType = when {
                isAtmTransfer -> TransactionType.TRANSFER
                parsed.direction == SmsDirection.IN -> TransactionType.INCOME
                else -> TransactionType.EXPENSE
            }
            val isInstaPayPending = source == TransactionSource.NOTIFICATION && sender.contains("instapay", ignoreCase = true)
            val isBizIncome = matchedWallet.accountMode == AccountMode.BUSINESS && txType == TransactionType.INCOME

            val tx = TransactionEntity(
                walletId = matchedWallet.id,
                toWalletId = if (isAtmTransfer) cashWallet!!.id else null,
                type = txType,
                amount = parsed.amount,
                note = when {
                    isAtmTransfer -> "سحب ATM (تحويل لكاش)"
                    isInstaPayPending -> "إنستا باي (في انتظار تأكيد البنك)"
                    else -> "$sender (${source.labelAr})"
                },
                counterparty = parsed.counterparty,
                source = source,
                settlementStatus = if (isBizIncome) SettlementStatus.PENDING else SettlementStatus.NONE,
                referenceId = parsed.referenceId,
                awaitingBankConfirm = isInstaPayPending,
                timestamp = timestampMs
            )
            linkedTxId = dao.insertTransaction(tx)

            if (!isInstaPayPending) {
                val newBalance = parsed.parsedBalance ?: if (txType == TransactionType.INCOME) {
                    matchedWallet.balance + parsed.amount
                } else {
                    matchedWallet.balance - parsed.amount
                }
                dao.updateWallet(matchedWallet.copy(balance = newBalance, updatedAt = System.currentTimeMillis()))
                if (isAtmTransfer && cashWallet != null) {
                    dao.updateWallet(cashWallet.copy(balance = cashWallet.balance + parsed.amount, updatedAt = System.currentTimeMillis()))
                }
            }
        }

        dao.insertSmsArchive(
            SmsArchiveEntity(
                smsHash = hash,
                sender = sender,
                simSubscriptionId = simSubscriptionId,
                walletId = matchedWallet?.id,
                walletName = matchedWallet?.name ?: sender,
                rawText = rawText,
                parsedAmount = parsed.amount,
                direction = parsed.direction,
                counterparty = parsed.counterparty,
                referenceId = parsed.referenceId,
                parsedBalance = parsed.parsedBalance,
                status = if (applyToBalance && linkedTxId != null) SmsProcessStatus.APPLIED else SmsProcessStatus.IGNORED,
                linkedTransactionId = linkedTxId,
                timestamp = timestampMs
            )
        )
    }

    suspend fun approvePossibleDuplicate(context: Context, sms: SmsArchiveEntity) {
        val dao = CashyDatabase.getInstance(context).cashyDao()
        val wallet = sms.walletId?.let { dao.getWalletById(it) } ?: return
        val amount = sms.parsedAmount ?: return
        if (sms.direction == SmsDirection.UNKNOWN) return

        val txType = if (sms.direction == SmsDirection.IN) TransactionType.INCOME else TransactionType.EXPENSE
        val isBizIncome = wallet.accountMode == AccountMode.BUSINESS && txType == TransactionType.INCOME
        val txId = dao.insertTransaction(
            TransactionEntity(
                walletId = wallet.id,
                type = txType,
                amount = amount,
                note = "${sms.sender} (معتمد يدوياً)",
                counterparty = sms.counterparty,
                source = TransactionSource.SMS,
                settlementStatus = if (isBizIncome) SettlementStatus.PENDING else SettlementStatus.NONE,
                referenceId = sms.referenceId,
                timestamp = sms.timestamp
            )
        )
        val newBalance = sms.parsedBalance ?: if (txType == TransactionType.INCOME) wallet.balance + amount else wallet.balance - amount
        dao.updateWallet(wallet.copy(balance = newBalance, updatedAt = System.currentTimeMillis()))
        dao.updateSmsArchive(sms.copy(status = SmsProcessStatus.APPLIED, linkedTransactionId = txId))
    }

    fun matchWallet(
        wallets: List<WalletEntity>,
        sender: String,
        simSubId: Int?,
        last4: String
    ): WalletEntity? {
        if (simSubId != null && simSubId > 0) {
            wallets.firstOrNull { it.simSubscriptionId == simSubId }?.let { return it }
        }
        if (last4.isNotBlank()) {
            wallets.firstOrNull { it.last4Digits == last4 }?.let { return it }
        }
        val sLower = sender.lowercase()
        wallets.firstOrNull { w ->
            w.senderId.isNotBlank() && w.senderId.split(",").any { alias ->
                val a = alias.trim().lowercase()
                a.isNotBlank() && sLower.contains(a)
            }
        }?.let { return it }
        return null
    }
}
