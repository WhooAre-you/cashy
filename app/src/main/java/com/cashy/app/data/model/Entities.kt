package com.cashy.app.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class WalletType(val labelAr: String) {
    CASH("كاش في اليد"),
    BANK_CARD("بنك / إنستا باي / تيلدا / فوري"),
    TELECOM_WALLET("محفظة موبايل (فودافون / اتصالات)"),
    CRYPTO_API("منصة كريبتو (API)")
}

enum class AccountMode(val labelAr: String) {
    PERSONAL("حساب شخصي"),
    BUSINESS("حساب تجاري")
}

enum class TransactionType(val labelAr: String) {
    EXPENSE("مصروف"),
    INCOME("دخل"),
    TRANSFER("تحويل بين محافظ"),
    RECONCILE("تسوية جرد")
}

enum class TransactionSource(val labelAr: String) {
    MANUAL("يدوي"),
    SMS("SMS"),
    NOTIFICATION("إشعار"),
    CRYPTO_API("API"),
    RECONCILE("جرد")
}

enum class SettlementStatus(val labelAr: String) {
    NONE("شخصي"),
    PENDING("لم يتم التسليم"),
    SETTLED("تم التسليم")
}

enum class SmsDirection(val labelAr: String) {
    IN("استلام (+)"),
    OUT("صرف/تحويل (-)"),
    UNKNOWN("غير محدد")
}

enum class SmsProcessStatus(val labelAr: String) {
    APPLIED("تم التسجيل"),
    POSSIBLE_DUPLICATE("محتمل تكرار"),
    IGNORED("تم التجاهل")
}

@Entity(tableName = "wallets")
data class WalletEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: WalletType,
    val accountMode: AccountMode = AccountMode.PERSONAL,
    val currency: String = "EGP",
    val balance: Double = 0.0,
    val phoneNumber: String = "",
    val last4Digits: String = "",
    val senderId: String = "",
    val simSubscriptionId: Int? = null,
    val customFeeRate: Double? = null,
    val apiKey: String = "",
    val apiSecret: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val walletId: Long,
    val toWalletId: Long? = null,
    val type: TransactionType,
    val amount: Double,
    val note: String = "",
    val counterparty: String = "",
    val source: TransactionSource = TransactionSource.MANUAL,
    val settlementStatus: SettlementStatus = SettlementStatus.NONE,
    val withFee: Boolean = false,
    val feeAmount: Double = 0.0,
    val referenceId: String = "",
    val awaitingBankConfirm: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
) {
    val totalWithFee: Double
        get() = if (withFee) amount + feeAmount else amount
}

@Entity(
    tableName = "sms_archive",
    indices = [Index(value = ["smsHash"], unique = true)]
)
data class SmsArchiveEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val smsHash: String,
    val sender: String,
    val simSubscriptionId: Int? = null,
    val walletId: Long? = null,
    val walletName: String = "",
    val rawText: String,
    val parsedAmount: Double? = null,
    val direction: SmsDirection = SmsDirection.UNKNOWN,
    val counterparty: String = "",
    val referenceId: String = "",
    val parsedBalance: Double? = null,
    val status: SmsProcessStatus = SmsProcessStatus.APPLIED,
    val linkedTransactionId: Long? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "personal_expenses")
data class PersonalExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Double,
    val category: String = "أخرى",
    val note: String = "",
    val deductedWalletId: Long? = null,
    val timestamp: Long = System.currentTimeMillis()
)
