package com.cashy.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun formatTime(ts: Long): String {
    return SimpleDateFormat("dd/MM hh:mm a", Locale("ar")).format(Date(ts))
}

private fun dayBounds(dayOffset: Int): Pair<Long, Long> {
    val cal = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, dayOffset)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val start = cal.timeInMillis
    val end = start + 86_400_000L - 1
    return start to end
}

private fun dayLabel(dayOffset: Int): String {
    return when (dayOffset) {
        0 -> "اليوم"
        -1 -> "أمس"
        else -> {
            val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, dayOffset) }
            SimpleDateFormat("dd/MM/yyyy", Locale.US).format(cal.time)
        }
    }
}

@Composable
fun DateArchiveBar(
    dayOffset: Int,
    showAllDates: Boolean,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onToggleAll: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(
                onClick = onPrevDay,
                enabled = !showAllDates,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
            ) { Text("< السابق", style = MaterialTheme.typography.labelSmall) }

            Text(
                text = if (showAllDates) "كل التواريخ" else dayLabel(dayOffset),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp)
            )

            OutlinedButton(
                onClick = onNextDay,
                enabled = !showAllDates && dayOffset < 0,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
            ) { Text("التالي >", style = MaterialTheme.typography.labelSmall) }
        }

        FilterChip(
            selected = showAllDates,
            onClick = onToggleAll,
            label = { Text("الأرشيف الكامل", style = MaterialTheme.typography.labelSmall) }
        )
    }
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
    onToggleBusinessCircle: (TransactionEntity) -> Unit,
    onEditTxClick: (TransactionEntity) -> Unit
) {
    var rateText by remember(settings.usdToEgpRate) { mutableStateOf(settings.usdToEgpRate.toString()) }
    var selectedWalletForDetail by remember { mutableStateOf<WalletEntity?>(null) }
    var dayOffset by remember { mutableIntStateOf(0) }
    var showAllDates by remember { mutableStateOf(false) }

    val (dayStart, dayEnd) = remember(dayOffset) { dayBounds(dayOffset) }
    val dayFilteredTx = remember(transactions, dayOffset, showAllDates, selectedWalletForDetail) {
        transactions.filter { tx ->
            val matchesWallet = selectedWalletForDetail == null ||
                tx.walletId == selectedWalletForDetail!!.id ||
                tx.toWalletId == selectedWalletForDetail!!.id
            val matchesDate = showAllDates || (tx.timestamp in dayStart..dayEnd)
            matchesWallet && matchesDate
        }
    }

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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF065F46), Color(0xFF047857), Color(0xFF0F172A))
                        )
                    )
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "إجمالي السيولة (${settings.activeProfile.labelAr})",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("الدولار:", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                            OutlinedTextField(
                                value = rateText,
                                onValueChange = {
                                    rateText = it
                                    it.toDoubleOrNull()?.let(onUpdateUsdRate)
                                },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = Color(0xFF34D399),
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.4f)
                                ),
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
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                "≈ $${formatMoney(summary.totalUsd)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFA7F3D0)
                            )
                        }
                        FilledTonalButton(
                            onClick = onSyncCryptoAndRates,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color.White.copy(alpha = 0.16f),
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("تحديث API", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.18f))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("الدخل", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f))
                            Text("+${formatMoney(summary.monthIncome)} ج", color = Color(0xFF6EE7B7), fontWeight = FontWeight.Bold)
                        }
                        Column {
                            Text("المصاريف", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f))
                            Text("-${formatMoney(summary.monthExpense)} ج", color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
                        }
                        Column {
                            Text("المحافظ", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f))
                            Text("${wallets.size}", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (settings.activeProfile == AccountMode.BUSINESS) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.4f)),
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
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF59E0B)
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
        }

        item {
            val rate = settings.usdToEgpRate
            fun sumType(t: WalletType): Double = wallets.filter { it.type == t }.sumOf {
                if (it.currency == "USD") it.balance * rate else it.balance
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("توزيع الفلوس حسب النوع", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Card(
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, Color(0xFF3B82F6).copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("🏦 بنوك وكروت", style = MaterialTheme.typography.labelSmall, color = Color(0xFF60A5FA))
                            Spacer(Modifier.height(4.dp))
                            Text("${formatMoney(sumType(WalletType.BANK_CARD))} ج", fontWeight = FontWeight.Bold)
                        }
                    }
                    Card(
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("🪙 كريبتو (API)", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFBBF24))
                            Spacer(Modifier.height(4.dp))
                            Text("${formatMoney(sumType(WalletType.CRYPTO_API))} ج", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Card(
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, Color(0xFFA855F7).copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("📱 محافظ الخطوط", style = MaterialTheme.typography.labelSmall, color = Color(0xFFC084FC))
                            Spacer(Modifier.height(4.dp))
                            Text("${formatMoney(sumType(WalletType.TELECOM_WALLET))} ج", fontWeight = FontWeight.Bold)
                        }
                    }
                    Card(
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("💵 كاش في اليد", style = MaterialTheme.typography.labelSmall, color = Color(0xFF34D399))
                            Spacer(Modifier.height(4.dp))
                            Text("${formatMoney(sumType(WalletType.CASH))} ج", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (wallets.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("بطاقاتك ومحافظك (اضغط لعرض معاملاتها)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (selectedWalletForDetail != null) {
                            TextButton(onClick = { selectedWalletForDetail = null }) {
                                Text("عرض الكل", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        wallets.forEach { w ->
                            val isSelected = selectedWalletForDetail?.id == w.id
                            val accent = when (w.type) {
                                WalletType.BANK_CARD -> Color(0xFF3B82F6)
                                WalletType.CRYPTO_API -> Color(0xFFF59E0B)
                                WalletType.TELECOM_WALLET -> Color(0xFFA855F7)
                                WalletType.CASH -> Color(0xFF10B981)
                            }
                            Card(
                                modifier = Modifier
                                    .width(170.dp)
                                    .clickable {
                                        selectedWalletForDetail = if (isSelected) null else w
                                    },
                                border = BorderStroke(if (isSelected) 2.dp else 1.dp, accent.copy(alpha = if (isSelected) 0.9f else 0.4f)),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) accent.copy(alpha = 0.14f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .background(accent)
                                    )
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(w.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                        val sub = w.phoneNumber.ifBlank { w.last4Digits.takeIf { it.isNotBlank() }?.let { "****$it" } ?: w.type.labelAr }
                                        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                        Text(
                                            if (w.currency == "USD") "$${formatMoney(w.balance)}" else "${formatMoney(w.balance)} ج",
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = accent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        selectedWalletForDetail?.let { "معاملات: ${it.name}" } ?: "يومية المعاملات",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    FilledTonalButton(onClick = onAddTransaction) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("معاملة")
                    }
                }
                DateArchiveBar(
                    dayOffset = dayOffset,
                    showAllDates = showAllDates,
                    onPrevDay = { dayOffset-- },
                    onNextDay = { if (dayOffset < 0) dayOffset++ },
                    onToggleAll = { showAllDates = !showAllDates }
                )
            }
        }

        if (dayFilteredTx.isEmpty()) {
            item {
                Text(
                    "لا توجد معاملات في هذا التاريخ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(dayFilteredTx, key = { it.id }) { tx ->
                val walletName = wallets.find { it.id == tx.walletId }?.name ?: ""
                TransactionCard(
                    tx = tx,
                    walletName = walletName,
                    showBusinessCircle = settings.activeProfile == AccountMode.BUSINESS,
                    onToggleCircle = { onToggleBusinessCircle(tx) },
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
    showBusinessCircle: Boolean = false,
    onToggleCircle: () -> Unit = {},
    onSettleClick: () -> Unit,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showBusinessCircle && tx.settlementStatus != SettlementStatus.NONE) {
                IconButton(onClick = onToggleCircle) {
                    if (tx.settlementStatus == SettlementStatus.SETTLED) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = "تم التسليم",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            Icons.Outlined.RadioButtonUnchecked,
                            contentDescription = "لم يتم التسليم",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                                "(أساسي ${formatMoney(tx.amount)} + عمولة ${formatMoney(tx.feeAmount)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                if (tx.settlementStatus != SettlementStatus.NONE && !showBusinessCircle) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val label = when {
                            tx.settlementStatus == SettlementStatus.PENDING -> "لم يتم التسليم"
                            tx.withFee -> "تم التسليم (برسوم)"
                            else -> "تم التسليم (بدون رسوم)"
                        }
                        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
}

@Composable
fun ExpensesScreen(
    expenses: List<PersonalExpenseEntity>,
    onAddExpense: () -> Unit,
    onDeleteExpense: (PersonalExpenseEntity) -> Unit
) {
    var dayOffset by remember { mutableIntStateOf(0) }
    var showAllDates by remember { mutableStateOf(false) }

    val (dayStart, dayEnd) = remember(dayOffset) { dayBounds(dayOffset) }
    val filtered = remember(expenses, dayOffset, showAllDates) {
        expenses.filter { e -> showAllDates || (e.timestamp in dayStart..dayEnd) }
    }
    val dayTotal = filtered.sumOf { it.amount }
    val monthTotal = expenses.sumOf { it.amount }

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
                Text("المصروفات اليومية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Button(onClick = onAddExpense) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("مصروف")
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(if (showAllDates) "إجمالي المعروض" else "مصروف ${dayLabel(dayOffset)}", style = MaterialTheme.typography.labelSmall)
                        Text("${formatMoney(dayTotal)} ج.م", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("إجمالي السجل", style = MaterialTheme.typography.labelSmall)
                        Text("${formatMoney(monthTotal)} ج.م", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            DateArchiveBar(
                dayOffset = dayOffset,
                showAllDates = showAllDates,
                onPrevDay = { dayOffset-- },
                onNextDay = { if (dayOffset < 0) dayOffset++ },
                onToggleAll = { showAllDates = !showAllDates }
            )
        }

        if (filtered.isEmpty()) {
            item {
                Text(
                    "مفيش مصروفات متسجلة في اليوم ده.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(filtered, key = { it.id }) { exp ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(exp.note, fontWeight = FontWeight.SemiBold)
                            Text("${exp.category} • ${formatTime(exp.timestamp)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("-${formatMoney(exp.amount)} ج", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                            IconButton(onClick = { onDeleteExpense(exp) }) {
                                Icon(Icons.Default.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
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
    activeProfile: AccountMode,
    onAddWallet: () -> Unit,
    onEditWallet: (WalletEntity) -> Unit,
    onReconcileWallet: (WalletEntity) -> Unit
) {
    var filter by remember { mutableStateOf("ALL") }
    val filtered = wallets.filter { w ->
        when (filter) {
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
                Text("محافظ ${activeProfile.labelAr}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
                        Text(w.name, fontWeight = FontWeight.Bold)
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
    onToggleBusinessCircle: (TransactionEntity) -> Unit,
    onSettleClick: (TransactionEntity) -> Unit,
    onEditTxClick: (TransactionEntity) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var dayOffset by remember { mutableIntStateOf(0) }
    var showAllDates by remember { mutableStateOf(false) }

    val (dayStart, dayEnd) = remember(dayOffset) { dayBounds(dayOffset) }
    val filtered = transactions.filter { tx ->
        val matchesDate = showAllDates || (tx.timestamp in dayStart..dayEnd)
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
        matchesDate && matchesStatus && matchesSearch
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("التجاري والتسليم (اضغط الدائرة للتسليم + العمولة)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        item {
            DateArchiveBar(
                dayOffset = dayOffset,
                showAllDates = showAllDates,
                onPrevDay = { dayOffset-- },
                onNextDay = { if (dayOffset < 0) dayOffset++ },
                onToggleAll = { showAllDates = !showAllDates }
            )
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
                showBusinessCircle = true,
                onToggleCircle = { onToggleBusinessCircle(tx) },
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
