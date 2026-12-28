package com.cashy.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cashy.app.data.model.*
import com.cashy.app.domain.SimInfoItem
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

fun formatMoney(value: Double): String {
    val df = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.US))
    return df.format(value)
}

private data class WalletPreset(
    val label: String,
    val defaultName: String,
    val senderId: String
)

private val bankPresets = listOf(
    WalletPreset("بنك مصر", "إنستا باي - بنك مصر", "BanqueMisr,Banque Misr,BM-Alerts"),
    WalletPreset("البنك الأهلي", "إنستا باي - الأهلي", "NBE,AlAhly"),
    WalletPreset("تيلدا", "تيلدا (Telda)", "Telda,BDC"),
    WalletPreset("فوري باي", "فوري باي (الكارت الأصفر)", "Fawry,FawryPay,myFawry"),
    WalletPreset("إنستا باي", "إنستا باي", "InstaPay"),
    WalletPreset("أخرى", "", "")
)

private val telecomPresets = listOf(
    WalletPreset("فودافون كاش", "فودافون كاش", "VF-Cash,VFCash,VodafoneCash,Vodafone Cash"),
    WalletPreset("اتصالات كاش", "اتصالات كاش", "EtisalatCash,Etisalat Cash"),
    WalletPreset("أورانج كاش", "أورانج كاش", "OrangeCash,Orange Cash"),
    WalletPreset("وي باي", "وي باي", "WEPay,WE-Pay"),
    WalletPreset("أخرى", "", "")
)

private val cryptoPresets = listOf(
    WalletPreset("Binance", "Binance", "Binance"),
    WalletPreset("Bybit", "Bybit", "Bybit"),
    WalletPreset("أخرى", "", "")
)

private val cashPresets = listOf(
    WalletPreset("كاش في إيدي", "كاش في إيدي", ""),
    WalletPreset("خزنة", "خزنة", ""),
    WalletPreset("أخرى", "", "")
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditWalletDialog(
    existing: WalletEntity? = null,
    defaultAccountMode: AccountMode = AccountMode.PERSONAL,
    activeSims: List<SimInfoItem>,
    onRequestPhonePermission: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (WalletEntity) -> Unit,
    onDelete: ((WalletEntity) -> Unit)? = null
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: WalletType.TELECOM_WALLET) }
    var mode by remember { mutableStateOf(existing?.accountMode ?: defaultAccountMode) }
    var balanceText by remember { mutableStateOf(existing?.balance?.toString() ?: "0") }
    var phone by remember { mutableStateOf(existing?.phoneNumber ?: "") }
    var last4 by remember { mutableStateOf(existing?.last4Digits ?: "") }
    var senderId by remember { mutableStateOf(existing?.senderId ?: "") }
    var selectedSimId by remember { mutableStateOf(existing?.simSubscriptionId) }
    var customFeeText by remember { mutableStateOf(existing?.customFeeRate?.toString() ?: "") }
    var apiKey by remember { mutableStateOf(existing?.apiKey ?: "") }
    var apiSecret by remember { mutableStateOf(existing?.apiSecret ?: "") }
    var selectedPresetLabel by remember { mutableStateOf(if (existing == null) "" else "أخرى") }

    val currentPresets = when (type) {
        WalletType.BANK_CARD -> bankPresets
        WalletType.TELECOM_WALLET -> telecomPresets
        WalletType.CRYPTO_API -> cryptoPresets
        WalletType.CASH -> cashPresets
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "إضافة محفظة / خط جديد" else "تعديل المحفظة") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("1) النوع:", style = MaterialTheme.typography.labelMedium)
                WalletType.entries.forEach { wt ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RadioButton(
                            selected = type == wt,
                            onClick = {
                                if (type != wt) {
                                    type = wt
                                    selectedPresetLabel = ""
                                    if (existing == null) {
                                        name = ""
                                        senderId = ""
                                    }
                                }
                            }
                        )
                        Text(wt.labelAr, style = MaterialTheme.typography.bodySmall)
                    }
                }

                HorizontalDivider()
                Text("2) اختر الجهة / المزود:", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    currentPresets.forEach { preset ->
                        FilterChip(
                            selected = selectedPresetLabel == preset.label,
                            onClick = {
                                selectedPresetLabel = preset.label
                                if (preset.label != "أخرى") {
                                    name = preset.defaultName
                                    senderId = preset.senderId
                                } else if (existing == null) {
                                    name = ""
                                    senderId = ""
                                }
                            },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                if (selectedPresetLabel == "أخرى" || name.isNotBlank() || existing != null) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("الاسم الظاهر في البرنامج") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (type == WalletType.BANK_CARD && selectedPresetLabel == "أخرى") {
                    OutlinedTextField(
                        value = senderId,
                        onValueChange = { senderId = it },
                        label = { Text("اسم المرسل في SMS (مثال: CIB, QNB)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (type == WalletType.BANK_CARD) {
                    OutlinedTextField(
                        value = last4,
                        onValueChange = { if (it.length <= 4) last4 = it },
                        label = { Text("آخر 4 أرقام في الكارت (اختياري)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (type == WalletType.TELECOM_WALLET) {
                    if (activeSims.isEmpty()) {
                        OutlinedButton(onClick = onRequestPhonePermission, modifier = Modifier.fillMaxWidth()) {
                            Text("قراءة شرائح الموبايل تلقائياً")
                        }
                    } else {
                        Text("ربط بشريحة على هذا الموبايل (اختياري):", style = MaterialTheme.typography.labelSmall)
                        activeSims.forEach { sim ->
                            FilterChip(
                                selected = selectedSimId == sim.subscriptionId,
                                onClick = {
                                    if (selectedSimId == sim.subscriptionId) {
                                        selectedSimId = null
                                    } else {
                                        selectedSimId = sim.subscriptionId
                                        if (sim.phoneNumber.isNotBlank()) {
                                            phone = sim.phoneNumber
                                        }
                                    }
                                },
                                label = { Text(sim.displayLabel) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("رقم الخط (يتعبى تلقائياً لو متاح أو اكتبه)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (type == WalletType.CRYPTO_API) {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Key (Read-Only)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiSecret,
                        onValueChange = { apiSecret = it },
                        label = { Text("API Secret (Read-Only)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (type != WalletType.CRYPTO_API) {
                    HorizontalDivider()
                    Text("تصنيف الحساب:", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccountMode.entries.forEach { am ->
                            FilterChip(
                                selected = mode == am,
                                onClick = { mode = am },
                                label = { Text(am.labelAr) }
                            )
                        }
                    }

                    if (mode == AccountMode.BUSINESS) {
                        OutlinedTextField(
                            value = customFeeText,
                            onValueChange = { customFeeText = it },
                            label = { Text("نسبة رسوم خاصة % (اختياري)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (type != WalletType.CRYPTO_API) {
                    OutlinedTextField(
                        value = balanceText,
                        onValueChange = { balanceText = it },
                        label = {
                            Text(
                                if (type == WalletType.CASH) "الرصيد الحالي (ج.م)"
                                else "الرصيد الحالي (اختياري - بيتسحب من رسائل SMS)"
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        "هيتم سحب الرصيد أوتوماتيك من الـ API أول ما تدوس حفظ.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim().ifBlank {
                        currentPresets.firstOrNull { it.label == selectedPresetLabel }?.defaultName.orEmpty()
                    }
                    if (cleanName.isNotEmpty()) {
                        onSave(
                            WalletEntity(
                                id = existing?.id ?: 0L,
                                name = cleanName,
                                type = type,
                                accountMode = if (type == WalletType.CRYPTO_API) AccountMode.PERSONAL else mode,
                                currency = if (type == WalletType.CRYPTO_API) "USD" else "EGP",
                                balance = balanceText.toDoubleOrNull() ?: 0.0,
                                phoneNumber = phone.trim(),
                                last4Digits = last4.trim(),
                                senderId = senderId.trim(),
                                simSubscriptionId = selectedSimId,
                                customFeeRate = customFeeText.toDoubleOrNull(),
                                apiKey = apiKey.trim(),
                                apiSecret = apiSecret.trim()
                            )
                        )
                    }
                }
            ) { Text("حفظ") }
        },
        dismissButton = {
            Row {
                if (existing != null && onDelete != null) {
                    TextButton(
                        onClick = { onDelete(existing) },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text("حذف") }
                }
                TextButton(onClick = onDismiss) { Text("إلغاء") }
            }
        }
    )
}

@Composable
fun AddTransactionDialog(
    wallets: List<WalletEntity>,
    onDismiss: () -> Unit,
    onSave: (walletId: Long, toWalletId: Long?, type: TransactionType, amount: Double, note: String, counterparty: String) -> Unit
) {
    val egpWallets = wallets.filter { it.currency == "EGP" }.ifEmpty { wallets }
    var txType by remember { mutableStateOf(TransactionType.EXPENSE) }
    var selectedFromId by remember { mutableStateOf(egpWallets.firstOrNull()?.id ?: 0L) }
    var selectedToId by remember { mutableStateOf(egpWallets.getOrNull(1)?.id ?: egpWallets.firstOrNull()?.id ?: 0L) }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var counterparty by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تسجيل معاملة جديدة") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER).forEach { t ->
                        FilterChip(
                            selected = txType == t,
                            onClick = { txType = t },
                            label = { Text(t.labelAr, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("المبلغ (ج.م)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(if (txType == TransactionType.TRANSFER) "من محفظة:" else "المحفظة:", style = MaterialTheme.typography.labelMedium)
                egpWallets.forEach { w ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selectedFromId == w.id, onClick = { selectedFromId = w.id })
                        Text("${w.name} (${formatMoney(w.balance)} ج)", style = MaterialTheme.typography.bodySmall)
                    }
                }

                if (txType == TransactionType.TRANSFER) {
                    Text("إلى محفظة:", style = MaterialTheme.typography.labelMedium)
                    egpWallets.forEach { w ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = selectedToId == w.id, onClick = { selectedToId = w.id })
                            Text(w.name, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                OutlinedTextField(
                    value = counterparty,
                    onValueChange = { counterparty = it },
                    label = { Text("الطرف الآخر / الرقم (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("ملاحظة / تصنيف") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = amountText.toDoubleOrNull() ?: 0.0
                    if (amt > 0 && selectedFromId != 0L) {
                        onSave(selectedFromId, selectedToId, txType, amt, note.trim(), counterparty.trim())
                    }
                }
            ) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
fun SettleChoiceDialog(
    tx: TransactionEntity,
    suggestedFee: Double,
    onDismiss: () -> Unit,
    onChoose: (withFee: Boolean) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تأكيد التسليم") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("المبلغ الأساسي: ${formatMoney(tx.amount)} ج.م", fontWeight = FontWeight.Bold)
                Text("اختر طريقة احتساب الرسوم (وتقدر تعدلها في أي وقت بعدين):", style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = { onChoose(true) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("تم التسليم + رسوم (+${formatMoney(suggestedFee)} ج = ${formatMoney(tx.amount + suggestedFee)} ج)")
                }
                OutlinedButton(
                    onClick = { onChoose(false) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("تم التسليم بدون رسوم (${formatMoney(tx.amount)} ج)")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
fun EditTransactionDialog(
    tx: TransactionEntity,
    wallets: List<WalletEntity>,
    suggestedFee: Double,
    onDismiss: () -> Unit,
    onSave: (TransactionEntity) -> Unit,
    onDelete: (TransactionEntity) -> Unit
) {
    var amountText by remember { mutableStateOf(tx.amount.toString()) }
    var note by remember { mutableStateOf(tx.note) }
    var counterparty by remember { mutableStateOf(tx.counterparty) }
    var walletId by remember { mutableStateOf(tx.walletId) }
    var status by remember { mutableStateOf(tx.settlementStatus) }
    var withFee by remember { mutableStateOf(tx.withFee) }
    var feeText by remember { mutableStateOf(tx.feeAmount.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تعديل المعاملة (مفتوح بالكامل)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("المبلغ الأساسي (ج.م)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = counterparty,
                    onValueChange = { counterparty = it },
                    label = { Text("الطرف الآخر / الرقم") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("الملاحظة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("المحفظة:", style = MaterialTheme.typography.labelMedium)
                wallets.forEach { w ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = walletId == w.id, onClick = { walletId = w.id })
                        Text(w.name, style = MaterialTheme.typography.bodySmall)
                    }
                }

                HorizontalDivider()
                Text("حالة التسليم (التجاري):", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettlementStatus.entries.forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = { status = st },
                            label = { Text(st.labelAr, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                if (status == SettlementStatus.SETTLED) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Checkbox(
                            checked = withFee,
                            onCheckedChange = { checked ->
                                withFee = checked
                                if (checked && (feeText.toDoubleOrNull() ?: 0.0) == 0.0) {
                                    feeText = suggestedFee.toString()
                                } else if (!checked) {
                                    feeText = "0"
                                }
                            }
                        )
                        Text("إضافة رسوم")
                    }
                    if (withFee) {
                        OutlinedTextField(
                            value = feeText,
                            onValueChange = { feeText = it },
                            label = { Text("قيمة الرسوم (قابلة للتعديل اليدوي)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = amountText.toDoubleOrNull() ?: tx.amount
                    val fee = if (status == SettlementStatus.SETTLED && withFee) (feeText.toDoubleOrNull() ?: 0.0) else 0.0
                    onSave(
                        tx.copy(
                            walletId = walletId,
                            amount = amt,
                            note = note.trim(),
                            counterparty = counterparty.trim(),
                            settlementStatus = status,
                            withFee = status == SettlementStatus.SETTLED && withFee,
                            feeAmount = fee
                        )
                    )
                }
            ) { Text("حفظ التعديل") }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = { onDelete(tx) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("حذف") }
                TextButton(onClick = onDismiss) { Text("إلغاء") }
            }
        }
    )
}

@Composable
fun ReconcileDialog(
    wallet: WalletEntity,
    onDismiss: () -> Unit,
    onConfirm: (actualBalance: Double, reason: String) -> Unit
) {
    var actualText by remember { mutableStateOf(wallet.balance.toString()) }
    val reasons = listOf("مصاريف غير مسجلة / رسالة موصلتش", "تحويل نسيت أسجله", "رسوم تحويل أو سحب", "دخل غير مسجل")
    var selectedReason by remember { mutableStateOf(reasons.first()) }
    val actualVal = actualText.toDoubleOrNull()
    val diff = if (actualVal != null) actualVal - wallet.balance else 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("جرد سريع: ${wallet.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("الرصيد المسجل حالياً: ${formatMoney(wallet.balance)} ${wallet.currency}", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = actualText,
                    onValueChange = { actualText = it },
                    label = { Text("الرصيد الفعلي الآن") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (diff != 0.0) {
                    Text(
                        text = if (diff < 0) "ناقص ${formatMoney(abs(diff))} عن المسجل" else "زيادة +${formatMoney(diff)} عن المسجل",
                        color = if (diff < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text("نسجل الفرق كإيه؟", style = MaterialTheme.typography.labelMedium)
                    reasons.forEach { r ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = selectedReason == r, onClick = { selectedReason = r })
                            Text(r, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (actualVal != null) onConfirm(actualVal, selectedReason)
                }
            ) { Text("تحديث الرصيد") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddPersonalExpenseDialog(
    wallets: List<WalletEntity>,
    onDismiss: () -> Unit,
    onSave: (amount: Double, category: String, note: String, deductWalletId: Long?) -> Unit
) {
    val categories = listOf("أكل وشرب", "مواصلات", "فواتير", "مشتريات", "قهوة/خروجة", "أخرى")
    var amountText by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(categories.first()) }
    var note by remember { mutableStateOf("") }
    var deductWalletId by remember { mutableStateOf<Long?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تسجيل مصروف يومي") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("المبلغ (ج.م)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("الفئة:", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("تفاصيل (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                val cashOrEgp = wallets.filter { it.currency == "EGP" }
                if (cashOrEgp.isNotEmpty()) {
                    Text("خصم من محفظة؟ (اختياري):", style = MaterialTheme.typography.labelSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = deductWalletId == null, onClick = { deductWalletId = null })
                        Text("مصروف مستقل (بدون خصم)", style = MaterialTheme.typography.bodySmall)
                    }
                    cashOrEgp.forEach { w ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = deductWalletId == w.id, onClick = { deductWalletId = w.id })
                            Text("${w.name} (${formatMoney(w.balance)} ج)", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = amountText.toDoubleOrNull() ?: 0.0
                    if (amt > 0) onSave(amt, category, note.trim(), deductWalletId)
                }
            ) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
