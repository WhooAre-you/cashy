package com.cashy.app.data.model

import androidx.room.Entity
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
    val timestamp: Long = System.currentTimeMillis()
) {
    val totalWithFee: Double
        get() = if (withFee) amount + feeAmount else amount
}
