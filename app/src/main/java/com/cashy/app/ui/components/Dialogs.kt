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
import java.util.Locale
import kotlin.math.abs

fun formatMoney(value: Double): String {
    return String.format(Locale.US, "%,.0f", value)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditWalletDialog(
    existing: WalletEntity? = null,
    activeSims: List<SimInfoItem>,
    onRequestPhonePermission: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (WalletEntity) -> Unit,
    onDelete: ((WalletEntity) -> Unit)? = null
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: WalletType.TELECOM_WALLET) }
    var mode by remember { mutableStateOf(existing?.accountMode ?: AccountMode.PERSONAL) }
    var balanceText by remember { mutableStateOf(existing?.balance?.toString() ?: "0") }
    var phone by remember { mutableStateOf(existing?.phoneNumber ?: "") }
    var last4 by remember { mutableStateOf(existing?.last4Digits ?: "") }
    var senderId by remember { mutableStateOf(existing?.senderId ?: "") }
    var selectedSimId by remember { mutableStateOf(existing?.simSubscriptionId) }
    var customFeeText by remember { mutableStateOf(existing?.customFeeRate?.toString() ?: "") }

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
                Text("النوع:", style = MaterialTheme.typography.labelMedium)
                WalletType.entries.forEach { wt ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RadioButton(selected = type == wt, onClick = { type = wt })
                        Text(wt.labelAr, style = MaterialTheme.typography.bodySmall)
                    }
                }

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

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم المحفظة / الخط") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (type == WalletType.TELECOM_WALLET) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("رقم الخط (مثال: 0100...)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (activeSims.isEmpty()) {
                        OutlinedButton(onClick = onRequestPhonePermission, modifier = Modifier.fillMaxWidth()) {
                            Text("قراءة شرائح الموبايل (Subscription ID)")
                        }
                    } else {
                        Text("ربط بشريحة على هذا الموبايل:", style = MaterialTheme.typography.labelSmall)
                        activeSims.forEach { sim ->
                            FilterChip(
                                selected = selectedSimId == sim.subscriptionId,
                                onClick = {
                                    selectedSimId = if (selectedSimId == sim.subscriptionId) null else sim.subscriptionId
                                },
                                label = { Text(sim.displayLabel) }
                            )
                        }
                    }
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
                    OutlinedTextField(
                        value = senderId,
                        onValueChange = { senderId = it },
                        label = { Text("اسم المرسل (مثال: Telda, Fawry, BanqueMisr)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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

                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text(if (type == WalletType.CRYPTO_API) "الرصيد بالدولار ($)" else "الرصيد الحالي (ج.م)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim()
                    if (cleanName.isNotEmpty()) {
                        onSave(
                            WalletEntity(
                                id = existing?.id ?: 0L,
                                name = cleanName,
                                type = type,
                                accountMode = mode,
                                currency = if (type == WalletType.CRYPTO_API) "USD" else "EGP",
                                balance = balanceText.toDoubleOrNull() ?: 0.0,
                                phoneNumber = phone.trim(),
                                last4Digits = last4.trim(),
                                senderId = senderId.trim(),
                                simSubscriptionId = selectedSimId,
                                customFeeRate = customFeeText.toDoubleOrNull()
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
