package com.cashy.app

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cashy.app.data.model.TransactionEntity
import com.cashy.app.data.model.WalletEntity
import com.cashy.app.domain.SimHelper
import com.cashy.app.domain.SimInfoItem
import com.cashy.app.ui.CashyViewModel
import com.cashy.app.ui.components.*
import com.cashy.app.ui.screens.*
import com.cashy.app.ui.theme.CashyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                CashyTheme {
                    CashyRoot()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashyRoot(vm: CashyViewModel = viewModel()) {
    val context = LocalContext.current
    val wallets by vm.wallets.collectAsStateWithLifecycle()
    val transactions by vm.transactions.collectAsStateWithLifecycle()
    val smsArchive by vm.smsArchive.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val syncStatus by vm.syncStatus.collectAsStateWithLifecycle()

    var currentTab by remember { mutableIntStateOf(0) }
    var showAddWallet by remember { mutableStateOf(false) }
    var editingWallet by remember { mutableStateOf<WalletEntity?>(null) }
    var reconcilingWallet by remember { mutableStateOf<WalletEntity?>(null) }
    var showAddTx by remember { mutableStateOf(false) }
    var settlingTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var editingTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var activeSims by remember { mutableStateOf<List<SimInfoItem>>(SimHelper.getActiveSims(context)) }

    val phonePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) activeSims = SimHelper.getActiveSims(context)
    }

    val smsPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms[Manifest.permission.READ_SMS] == true) {
            vm.scanHistoricalSms()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Cashy") })
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("الرئيسية") }
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = null) },
                    label = { Text("المحافظ") }
                )
                NavigationBarItem(
                    selected = currentTab == 2,
                    onClick = { currentTab = 2 },
                    icon = { Icon(Icons.Default.ListAlt, contentDescription = null) },
                    label = { Text("التجاري") }
                )
                NavigationBarItem(
                    selected = currentTab == 3,
                    onClick = { currentTab = 3 },
                    icon = { Icon(Icons.Default.Sms, contentDescription = null) },
                    label = { Text("الرسائل") }
                )
                NavigationBarItem(
                    selected = currentTab == 4,
                    onClick = { currentTab = 4 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("الإعدادات") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (currentTab) {
                0 -> DashboardScreen(
                    summary = summary,
                    settings = settings,
                    wallets = wallets,
                    transactions = transactions,
                    syncStatus = syncStatus,
                    onSyncCryptoAndRates = vm::syncCryptoAndRates,
                    onUpdateUsdRate = vm::updateUsdRate,
                    onAddTransaction = { showAddTx = true },
                    onSettleClick = { settlingTx = it },
                    onEditTxClick = { editingTx = it }
                )
                1 -> WalletsScreen(
                    wallets = wallets,
                    usdRate = settings.usdToEgpRate,
                    syncStatus = syncStatus,
                    onAddWallet = {
                        activeSims = SimHelper.getActiveSims(context)
                        showAddWallet = true
                    },
                    onEditWallet = {
                        activeSims = SimHelper.getActiveSims(context)
                        editingWallet = it
                    },
                    onReconcileWallet = { reconcilingWallet = it }
                )
                2 -> BusinessAndLogsScreen(
                    wallets = wallets,
                    transactions = transactions,
                    onSettleClick = { settlingTx = it },
                    onEditTxClick = { editingTx = it }
                )
                3 -> SmsArchiveScreen(
                    smsList = smsArchive,
                    wallets = wallets,
                    hasCloudSync = settings.cloudSyncUrl.isNotBlank(),
                    syncStatus = syncStatus,
                    onScanInbox = vm::scanHistoricalSms,
                    onRequestSmsPermission = {
                        smsPermLauncher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
                    },
                    onPullCloudSms = vm::pullCloudForwardedSms,
                    onApproveDuplicate = vm::approvePossibleDuplicate
                )
                4 -> SettingsAndOtaScreen(
                    settings = settings,
                    onUpdateFeeConfig = vm::updateFeeConfig,
                    onToggleForwarder = vm::setForwarderMode,
                    onUpdateCloudSync = vm::updateCloudSync,
                    onRequestSmsPermissions = {
                        smsPermLauncher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
                    }
                )
            }
        }
    }

    if (showAddWallet || editingWallet != null) {
        AddEditWalletDialog(
            existing = editingWallet,
            activeSims = activeSims,
            onRequestPhonePermission = { phonePermLauncher.launch(Manifest.permission.READ_PHONE_STATE) },
            onDismiss = {
                showAddWallet = false
                editingWallet = null
            },
            onSave = { w ->
                vm.saveWallet(w)
                showAddWallet = false
                editingWallet = null
            },
            onDelete = { w ->
                vm.deleteWallet(w)
                showAddWallet = false
                editingWallet = null
            }
        )
    }

    if (showAddTx) {
        AddTransactionDialog(
            wallets = wallets,
            onDismiss = { showAddTx = false },
            onSave = { fromId, toId, type, amt, note, counter ->
                vm.addTransaction(fromId, toId, type, amt, note, counter)
                showAddTx = false
            }
        )
    }

    settlingTx?.let { tx ->
        SettleChoiceDialog(
            tx = tx,
            suggestedFee = vm.calculateSuggestedFee(tx),
            onDismiss = { settlingTx = null },
            onChoose = { withFee ->
                vm.settleTransaction(tx, withFee)
                settlingTx = null
            }
        )
    }

    editingTx?.let { tx ->
        EditTransactionDialog(
            tx = tx,
            wallets = wallets,
            suggestedFee = vm.calculateSuggestedFee(tx),
            onDismiss = { editingTx = null },
            onSave = { updated ->
                vm.updateTransactionFull(tx, updated)
                editingTx = null
            },
            onDelete = {
                vm.deleteTransaction(tx)
                editingTx = null
            }
        )
    }

    reconcilingWallet?.let { w ->
        ReconcileDialog(
            wallet = w,
            onDismiss = { reconcilingWallet = null },
            onConfirm = { actual, reason ->
                vm.reconcileWallet(w.id, actual, reason)
                reconcilingWallet = null
            }
        )
    }
}
