package com.cashy.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cashy.app.BuildConfig
import com.cashy.app.data.AppSettings
import com.cashy.app.data.model.*
import com.cashy.app.domain.SmsInboxScanner
import com.cashy.app.ota.OtaUpdater
import com.cashy.app.ota.ReleaseInfo
import com.cashy.app.ui.DashboardSummary
import com.cashy.app.ui.components.formatMoney
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatTime(ts: Long): String {
    return SimpleDateFormat("dd/MM hh:mm a", Locale("ar")).format(Date(ts))
}

@Composable
fun DashboardScreen(
    summary: DashboardSummary,
    settings: AppSettings,
    wallets: List<WalletEntity>,
    transactions: List<TransactionEntity>,
    syncStatus: String,
    onSyncCryptoAndRates: () -> Unit,
    onUpdateUsdRate: (Double) -> Unit,
    onAddTransaction: () -> Unit,
    onSettleClick: (TransactionEntity) -> Unit,
    onEditTxClick: (TransactionEntity) -> Unit
) {
    var rateText by remember(settings.usdToEgpRate) { mutableStateOf(settings.usdToEgpRate.toString()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (syncStatus.isNotBlank()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Text(syncStatus, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("إجمالي السيولة", style = MaterialTheme.typography.labelLarge)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("الدولار:", style = MaterialTheme.typography.labelSmall)
                            OutlinedTextField(
                                value = rateText,
                                onValueChange = {
                                    rateText = it
                                    it.toDoubleOrNull()?.let(onUpdateUsdRate)
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.width(82.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "${formatMoney(summary.totalEgp)} ج.م",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "≈ $${formatMoney(summary.totalUsd)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(onClick = onSyncCryptoAndRates) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("تحديث API", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    HorizontalDivider()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("الدخل", style = MaterialTheme.typography.labelSmall)
                            Text("+${formatMoney(summary.monthIncome)} ج", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        Column {
                            Text("المصاريف", style = MaterialTheme.typography.labelSmall)
                            Text("-${formatMoney(summary.monthExpense)} ج", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        }
                        Column {
                            Text("المحافظ", style = MaterialTheme.typography.labelSmall)
                            Text("${wallets.size}", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("معلق (لم يتم التسليم)", style = MaterialTheme.typography.labelSmall)
                        Text(
                            "${formatMoney(summary.pendingBusinessTotal)} ج (${summary.pendingCount})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("إجمالي الرسوم المضافة", style = MaterialTheme.typography.labelSmall)
                        Text(
                            "+${formatMoney(summary.totalFeesEarned)} ج",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item {
            val rate = settings.usdToEgpRate
            fun sumType(t: WalletType): Double = wallets.filter { it.type == t }.sumOf {
                if (it.currency == "USD") it.balance * rate else it.balance
            }
            val bankTotal = sumType(WalletType.BANK_CARD)
            val cryptoTotal = sumType(WalletType.CRYPTO_API)
            val telecomTotal = sumType(WalletType.TELECOM_WALLET)
            val cashTotal = sumType(WalletType.CASH)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("توزيع الفلوس حسب النوع", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Card(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("🏦 بنوك وكروت", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Text("${formatMoney(bankTotal)} ج", fontWeight = FontWeight.Bold)
                        }
                    }
                    Card(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("🪙 كريبتو (API)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Text("${formatMoney(cryptoTotal)} ج", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Card(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("📱 محافظ الخطوط", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Text("${formatMoney(telecomTotal)} ج", fontWeight = FontWeight.Bold)
                        }
                    }
                    Card(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("💵 كاش في اليد", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Text("${formatMoney(cashTotal)} ج", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("آخر الحركات (اضغط للتعديل)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                FilledTonalButton(onClick = onAddTransaction) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("معاملة")
                }
            }
        }

        if (transactions.isEmpty()) {
            item {
                Text(
                    "لسه مفيش معاملات مسجلة. ابدأ بإضافة محافظك أو سحب رسائل الـ SMS!",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(transactions.take(15), key = { it.id }) { tx ->
                val walletName = wallets.find { it.id == tx.walletId }?.name ?: ""
                TransactionCard(
                    tx = tx,
                    walletName = walletName,
                    onSettleClick = { onSettleClick(tx) },
                    onClick = { onEditTxClick(tx) }
                )
            }
        }
    }
}

@Composable
fun TransactionCard(
    tx: TransactionEntity,
    walletName: String,
    onSettleClick: () -> Unit,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tx.note.ifBlank { tx.type.labelAr }, fontWeight = FontWeight.SemiBold)
                    val sub = listOfNotNull(
                        walletName.takeIf { it.isNotBlank() },
                        tx.counterparty.takeIf { it.isNotBlank() },
                        formatTime(tx.timestamp)
                    ).joinToString(" • ")
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    val sign = when (tx.type) {
                        TransactionType.INCOME -> "+"
                        TransactionType.EXPENSE -> "-"
                        TransactionType.TRANSFER -> "⇄ "
                        TransactionType.RECONCILE -> ""
                    }
                    Text(
                        "$sign${formatMoney(tx.totalWithFee)} ج",
                        fontWeight = FontWeight.Bold,
                        color = when (tx.type) {
                            TransactionType.INCOME -> MaterialTheme.colorScheme.primary
                            TransactionType.EXPENSE -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                    )
                    if (tx.withFee && tx.feeAmount > 0) {
                        Text(
                            "(أساسي ${formatMoney(tx.amount)} + رسوم ${formatMoney(tx.feeAmount)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (tx.settlementStatus != SettlementStatus.NONE) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(
                        onClick = onClick,
                        label = {
                            val label = when {
                                tx.settlementStatus == SettlementStatus.PENDING -> "لم يتم التسليم"
                                tx.withFee -> "تم التسليم (برسوم)"
                                else -> "تم التسليم (بدون رسوم)"
                            }
                            Text(label, style = MaterialTheme.typography.labelSmall)
                        }
                    )
                    if (tx.settlementStatus == SettlementStatus.PENDING) {
                        Button(onClick = onSettleClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                            Text("تم التسليم", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WalletsScreen(
    wallets: List<WalletEntity>,
    usdRate: Double,
    syncStatus: String,
    onAddWallet: () -> Unit,
    onEditWallet: (WalletEntity) -> Unit,
    onReconcileWallet: (WalletEntity) -> Unit
) {
    var filter by remember { mutableStateOf("ALL") }
    val filtered = wallets.filter { w ->
        when (filter) {
            "BUSINESS" -> w.accountMode == AccountMode.BUSINESS
            "CASH" -> w.type == WalletType.CASH
            "BANK" -> w.type == WalletType.BANK_CARD
            "TELECOM" -> w.type == WalletType.TELECOM_WALLET
            "CRYPTO" -> w.type == WalletType.CRYPTO_API
            else -> true
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (syncStatus.isNotBlank()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Text(syncStatus, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("المحافظ والخطوط", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Button(onClick = onAddWallet) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("إضافة")
                }
            }
        }

        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "ALL" to "الكل",
                    "BUSINESS" to "تجاري فقط",
                    "TELECOM" to "خطوط كاش",
                    "BANK" to "بنوك وكروت",
                    "CASH" to "كاش",
                    "CRYPTO" to "كريبتو"
                ).forEach { (key, label) ->
                    FilterChip(selected = filter == key, onClick = { filter = key }, label = { Text(label) })
                }
            }
        }

        items(filtered, key = { it.id }) { w ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEditWallet(w) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(w.name, fontWeight = FontWeight.Bold)
                            if (w.accountMode == AccountMode.BUSINESS) {
                                Text("تجاري", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        val details = listOfNotNull(
                            w.phoneNumber.takeIf { it.isNotBlank() },
                            w.last4Digits.takeIf { it.isNotBlank() }?.let { "****$it" },
                            w.senderId.takeIf { it.isNotBlank() },
                            w.simSubscriptionId?.let { "SIM#$it" }
                        ).joinToString(" • ").ifBlank { w.type.labelAr }
                        Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                if (w.currency == "USD") "$${formatMoney(w.balance)}" else "${formatMoney(w.balance)} ج",
                                fontWeight = FontWeight.Bold
                            )
                            if (w.currency == "USD") {
                                Text("≈ ${formatMoney(w.balance * usdRate)} ج", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        OutlinedButton(
                            onClick = { onReconcileWallet(w) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("جرد", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BusinessAndLogsScreen(
    wallets: List<WalletEntity>,
    transactions: List<TransactionEntity>,
    onSettleClick: (TransactionEntity) -> Unit,
    onEditTxClick: (TransactionEntity) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }

    val filtered = transactions.filter { tx ->
        val matchesStatus = when (statusFilter) {
            "PENDING" -> tx.settlementStatus == SettlementStatus.PENDING
            "SETTLED_FEE" -> tx.settlementStatus == SettlementStatus.SETTLED && tx.withFee
            "SETTLED_NO_FEE" -> tx.settlementStatus == SettlementStatus.SETTLED && !tx.withFee
            else -> true
        }
        val q = search.trim()
        val walletName = wallets.find { it.id == tx.walletId }?.name ?: ""
        val matchesSearch = q.isEmpty() ||
            tx.note.contains(q, ignoreCase = true) ||
            tx.counterparty.contains(q, ignoreCase = true) ||
            walletName.contains(q, ignoreCase = true) ||
            tx.amount.toString().contains(q)
        matchesStatus && matchesSearch
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("السجل والتسليم التجاري", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("بحث بالمبلغ، الرقم، الاسم، أو المحفظة...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "ALL" to "الكل",
                    "PENDING" to "لم يتم التسليم",
                    "SETTLED_FEE" to "تم التسليم (برسوم)",
                    "SETTLED_NO_FEE" to "تم التسليم (بدون رسوم)"
                ).forEach { (k, label) ->
                    FilterChip(selected = statusFilter == k, onClick = { statusFilter = k }, label = { Text(label) })
                }
            }
        }
        items(filtered, key = { it.id }) { tx ->
            val walletName = wallets.find { it.id == tx.walletId }?.name ?: ""
            TransactionCard(
                tx = tx,
                walletName = walletName,
                onSettleClick = { onSettleClick(tx) },
                onClick = { onEditTxClick(tx) }
            )
        }
    }
}

@Composable
fun SmsArchiveScreen(
    smsList: List<SmsArchiveEntity>,
    wallets: List<WalletEntity>,
    hasCloudSync: Boolean,
    syncStatus: String,
    onScanInbox: () -> Unit,
    onRequestSmsPermission: () -> Unit,
    onPullCloudSms: () -> Unit,
    onApproveDuplicate: (SmsArchiveEntity) -> Unit
) {
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var dirFilter by remember { mutableStateOf("ALL") }
    var timeFilter by remember { mutableStateOf("ALL") }
    var walletFilter by remember { mutableStateOf<Long?>(null) }

    val now = System.currentTimeMillis()
    val filtered = smsList.filter { s ->
        val matchesDir = when (dirFilter) {
            "IN" -> s.direction == SmsDirection.IN
            "OUT" -> s.direction == SmsDirection.OUT
            "DUP" -> s.status == SmsProcessStatus.POSSIBLE_DUPLICATE
            else -> true
        }
        val matchesTime = when (timeFilter) {
            "TODAY" -> now - s.timestamp <= 86_400_000L
            "WEEK" -> now - s.timestamp <= 7 * 86_400_000L
            else -> true
        }
        val matchesWallet = walletFilter == null || s.walletId == walletFilter
        val q = search.trim()
        val matchesQuery = q.isEmpty() ||
            s.rawText.contains(q, ignoreCase = true) ||
            s.sender.contains(q, ignoreCase = true) ||
            s.walletName.contains(q, ignoreCase = true) ||
            s.counterparty.contains(q, ignoreCase = true) ||
            (s.parsedAmount?.toString()?.contains(q) == true)

        matchesDir && matchesTime && matchesWallet && matchesQuery
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("سجل رسائل SMS", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (hasCloudSync) {
                        OutlinedButton(
                            onClick = onPullCloudSms,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("سحابة", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Button(
                        onClick = {
                            if (SmsInboxScanner.hasReadSmsPermission(context)) onScanInbox()
                            else onRequestSmsPermission()
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("سحب القديمة", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        if (syncStatus.isNotBlank()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Text(syncStatus, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("ابحث بمبلغ، رقم، اسم مرسل، أو نص الرسالة...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL" to "الكل", "IN" to "استلام (+)", "OUT" to "صرف (-)", "DUP" to "محتمل تكرار").forEach { (k, l) ->
                    FilterChip(selected = dirFilter == k, onClick = { dirFilter = k }, label = { Text(l) })
                }
                listOf("ALL" to "كل الأوقات", "TODAY" to "24 ساعة", "WEEK" to "7 أيام").forEach { (k, l) ->
                    FilterChip(selected = timeFilter == k, onClick = { timeFilter = k }, label = { Text(l) })
                }
            }
        }

        if (wallets.isNotEmpty()) {
            item {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = walletFilter == null, onClick = { walletFilter = null }, label = { Text("كل المحافظ") })
                    wallets.forEach { w ->
                        FilterChip(
                            selected = walletFilter == w.id,
                            onClick = { walletFilter = if (walletFilter == w.id) null else w.id },
                            label = { Text(w.name) }
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Text(
                    "مفيش رسائل مطابقة. اضغط 'سحب القديمة' لجلب رسائل البنوك والمحافظ من صندوق الوارد.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(filtered, key = { it.id }) { sms ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${sms.walletName} (${sms.sender})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                            sms.parsedAmount?.let { amt ->
                                val sign = if (sms.direction == SmsDirection.IN) "+" else if (sms.direction == SmsDirection.OUT) "-" else ""
                                Text(
                                    "$sign${formatMoney(amt)} ج",
                                    fontWeight = FontWeight.Bold,
                                    color = if (sms.direction == SmsDirection.IN) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        Text(sms.rawText, style = MaterialTheme.typography.bodySmall)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(formatTime(sms.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (sms.status == SmsProcessStatus.POSSIBLE_DUPLICATE) {
                                OutlinedButton(
                                    onClick = { onApproveDuplicate(sms) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) {
                                    Text("اعتماد كمعاملة مستقلة", style = MaterialTheme.typography.labelSmall)
                                }
                            } else {
                                Text(sms.status.labelAr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsAndOtaScreen(
    settings: AppSettings,
    onUpdateFeeConfig: (Double, Double) -> Unit,
    onToggleForwarder: (Boolean) -> Unit,
    onUpdateCloudSync: (String, String) -> Unit,
    onRequestSmsPermissions: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var feeRateText by remember(settings.defaultFeeRate) { mutableStateOf(settings.defaultFeeRate.toString()) }
    var minFeeText by remember(settings.minFeeEgp) { mutableStateOf(settings.minFeeEgp.toString()) }
    var syncUrlText by remember(settings.cloudSyncUrl) { mutableStateOf(settings.cloudSyncUrl) }
    var syncKeyText by remember(settings.cloudSyncKey) { mutableStateOf(settings.cloudSyncKey) }

    var checking by remember { mutableStateOf(false) }
    var releaseInfo by remember { mutableStateOf<ReleaseInfo?>(null) }
    var otaStatus by remember { mutableStateOf("") }
    var downloadProgress by remember { mutableStateOf<Float?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("الإعدادات والصلاحيات والتحديثات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("صلاحيات الالتقاط التلقائي", fontWeight = FontWeight.Bold)
                    Button(onClick = onRequestSmsPermissions, modifier = Modifier.fillMaxWidth()) {
                        Text("1. تفعيل صلاحية قراءة واستقبال الـ SMS")
                    }
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("2. تفعيل قراءة إشعارات InstaPay و Telda")
                    }
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            context.startActivity(intent)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("3. استثناء التطبيق من توفير البطارية")
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Text(
                            "ملحوظة أندرويد 13+: لو زر الإشعارات مقفول، افتح معلومات التطبيق -> الثلاث نقط فوق -> Allow restricted settings.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("إعدادات الرسوم التجارية (أقرب 5)", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = feeRateText,
                        onValueChange = { feeRateText = it },
                        label = { Text("نسبة الرسوم الافتراضية (%)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = minFeeText,
                        onValueChange = { minFeeText = it },
                        label = { Text("الحد الأدنى للرسوم (ج.م)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onUpdateFeeConfig(
                                feeRateText.toDoubleOrNull() ?: 2.0,
                                minFeeText.toDoubleOrNull() ?: 5.0
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("حفظ إعدادات الرسوم") }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("المزامنة السحابية ووضع الموبايل المساعد (Forwarder)", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = syncUrlText,
                        onValueChange = { syncUrlText = it },
                        label = { Text("رابط Firebase Realtime DB (مثال: https://xxx.firebaseio.com)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = syncKeyText,
                        onValueChange = { syncKeyText = it },
                        label = { Text("كود الربط السري (نفس الكود على الموبايلين)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onUpdateCloudSync(syncUrlText, syncKeyText) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("حفظ إعدادات السحابة") }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("تفعيل وضع الموبايل المساعد (Forwarder)", fontWeight = FontWeight.SemiBold)
                            Text(
                                "شغّله على الموبايل التاني فقط لرفع رسائل الـ SMS بالواي فاي",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = settings.forwarderMode, onCheckedChange = onToggleForwarder)
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("تحديثات التطبيق (OTA)", fontWeight = FontWeight.Bold)
                            Text("الإصدار الحالي: v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(
                            enabled = !checking && downloadProgress == null,
                            onClick = {
                                scope.launch {
                                    checking = true
                                    otaStatus = "جاري التحقق من GitHub Releases..."
                                    OtaUpdater.checkLatestRelease().onSuccess { info ->
                                        releaseInfo = info
                                        otaStatus = if (info.isNewer) "يتوفر إصدار جديد: ${info.tagName}" else "أنت على أحدث إصدار (${info.tagName})"
                                    }.onFailure { err ->
                                        otaStatus = err.message ?: "تعذر التحقق"
                                    }
                                    checking = false
                                }
                            }
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "فحص التحديثات")
                        }
                    }

                    if (otaStatus.isNotBlank()) Text(otaStatus, style = MaterialTheme.typography.bodySmall)
                    downloadProgress?.let { prog ->
                        LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth())
                        Text("${(prog * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    }
                    releaseInfo?.takeIf { it.isNewer }?.let { info ->
                        Button(
                            enabled = downloadProgress == null,
                            onClick = {
                                scope.launch {
                                    downloadProgress = 0f
                                    OtaUpdater.downloadApk(context, info.apkDownloadUrl) { down, total ->
                                        if (total > 0) downloadProgress = down.toFloat() / total.toFloat()
                                    }.onSuccess { file ->
                                        downloadProgress = null
                                        otaStatus = "تم التحميل، جاري فتح التثبيت..."
                                        OtaUpdater.installApk(context, file)
                                    }.onFailure { err ->
                                        downloadProgress = null
                                        otaStatus = err.message ?: "فشل التحميل"
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("تحميل وتثبيت ${info.tagName}")
                        }
                    }
                }
            }
        }
    }
}
