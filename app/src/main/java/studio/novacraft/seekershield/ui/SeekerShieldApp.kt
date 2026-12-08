package studio.novacraft.seekershield.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAlert
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import studio.novacraft.seekershield.camera.CameraQrScannerView
import studio.novacraft.seekershield.domain.AlertCondition
import studio.novacraft.seekershield.domain.PriceAlertEvaluator
import studio.novacraft.seekershield.domain.RiskFlag
import studio.novacraft.seekershield.domain.RiskLevel
import studio.novacraft.seekershield.domain.SolanaPresets
import studio.novacraft.seekershield.domain.TokenAuditReport
import studio.novacraft.seekershield.wallet.SolanaMwaBridge

private val BgDeep = Color(0xFF090D16)
private val SurfaceCard = Color(0xFF111827)
private val SurfaceElevated = Color(0xFF182235)
private val NeonMint = Color(0xFF14F195)
private val SolanaPurple = Color(0xFF9945FF)
private val WarnAmber = Color(0xFFF59E0B)
private val DangerRed = Color(0xFFEF4444)
private val TextPrimary = Color(0xFFF3F4F6)
private val TextMuted = Color(0xFF9CA3AF)

private val SeekerColorScheme = darkColorScheme(
    primary = NeonMint,
    onPrimary = BgDeep,
    secondary = SolanaPurple,
    background = BgDeep,
    surface = SurfaceCard,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    error = DangerRed
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeekerShieldApp(vm: MainViewModel) {
    val state by vm.ui.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearToast()
        }
    }

    MaterialTheme(colorScheme = SeekerColorScheme) {
        Scaffold(
            containerColor = BgDeep,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = BgDeep,
                        titleContentColor = TextPrimary
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = NeonMint,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text("SeekerShield", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Text(
                                    "CoinGecko Onchain + Solana RPC",
                                    color = TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar(containerColor = SurfaceCard) {
                    NavigationBarItem(
                        selected = state.selectedTab == 0,
                        onClick = { vm.selectTab(0) },
                        icon = { Icon(Icons.Default.Radar, contentDescription = "Radar") },
                        label = { Text("Radar") }
                    )
                    NavigationBarItem(
                        selected = state.selectedTab == 1,
                        onClick = { vm.selectTab(1) },
                        icon = { Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan") },
                        label = { Text("QR Scan") }
                    )
                    NavigationBarItem(
                        selected = state.selectedTab == 2,
                        onClick = { vm.selectTab(2) },
                        icon = { Icon(Icons.Default.Notifications, contentDescription = "Alerts") },
                        label = { Text("Alerts (${state.alerts.count { it.enabled }})") }
                    )
                    NavigationBarItem(
                        selected = state.selectedTab == 3,
                        onClick = { vm.selectTab(3) },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Wallet") },
                        label = { Text("Wallet") }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (state.selectedTab) {
                    0 -> RadarScreen(state, vm)
                    1 -> QrScanScreen(vm)
                    2 -> AlertsScreen(state, vm)
                    3 -> WalletSettingsScreen(state, vm)
                }
            }
        }
    }
}

@Composable
private fun RadarScreen(state: MainUiState, vm: MainViewModel) {
    val context = LocalContext.current
    var showSwapGuardDialog by remember { mutableStateOf<TokenAuditReport?>(null) }
    var showQuickAlertDialog by remember { mutableStateOf<TokenAuditReport?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = state.inputText,
                    onValueChange = { vm.updateInput(it) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Paste mint, Solana Pay URI, or DEX URL", fontSize = 13.sp) }
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { vm.scanInput(state.inputText) },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonMint, contentColor = BgDeep),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Scan")
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SolanaPresets.featured.forEach { preset ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceElevated)
                            .border(1.dp, Color(0xFF28354D), RoundedCornerShape(10.dp))
                            .clickable { vm.scanInput(preset.mint) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(preset.symbol, fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 13.sp)
                            Spacer(Modifier.width(6.dp))
                            Text(preset.tag, color = NeonMint, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        if (state.isLoading) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(color = NeonMint, modifier = Modifier.size(28.dp))
                        Column {
                            Text("Verifying Live Mainnet Telemetry...", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Querying CoinGecko Onchain API & Solana RPC in parallel",
                                color = TextMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        val report = state.currentReport
        if (report != null && !state.isLoading) {
            item {
                TokenSummaryCard(
                    report = report,
                    parseNote = state.parseNote,
                    onArmAlert = { showQuickAlertDialog = report },
                    onSwapClick = {
                        if (report.riskLevel == RiskLevel.CRITICAL || report.riskLevel == RiskLevel.ELEVATED) {
                            showSwapGuardDialog = report
                        } else {
                            SolanaMwaBridge.openJupiterSwap(context, report.mint)
                        }
                    }
                )
            }

            item {
                Text(
                    "ON-CHAIN & MARKET VERIFICATION CHECKS",
                    color = TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            items(report.flags) { flag ->
                RiskFlagRow(flag)
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    val swapTarget = showSwapGuardDialog
    if (swapTarget != null) {
        AlertDialog(
            onDismissRequest = { showSwapGuardDialog = null },
            containerColor = SurfaceCard,
            title = {
                Text("High-Risk Swap Guard (${swapTarget.score}/100)", color = DangerRed, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "SeekerShield flagged ${swapTarget.market?.symbol ?: swapTarget.mint.take(8)} as ${swapTarget.riskLevel.label}. " +
                        "Review active authorities and holder concentration before opening Jupiter Swap.",
                    color = TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSwapGuardDialog = null
                        SolanaMwaBridge.openJupiterSwap(context, swapTarget.mint)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White)
                ) { Text("Proceed to Jupiter") }
            },
            dismissButton = {
                TextButton(onClick = { showSwapGuardDialog = null }) { Text("Cancel") }
            }
        )
    }

    val alertTarget = showQuickAlertDialog
    if (alertTarget != null) {
        QuickAlertDialog(
            report = alertTarget,
            onDismiss = { showQuickAlertDialog = null },
            onConfirm = { cond, threshold ->
                vm.addAlert(
                    mint = alertTarget.mint,
                    symbol = alertTarget.market?.symbol ?: alertTarget.mint.take(6),
                    condition = cond,
                    threshold = threshold
                )
                showQuickAlertDialog = null
            }
        )
    }
}

@Composable
private fun TokenSummaryCard(
    report: TokenAuditReport,
    parseNote: String?,
    onArmAlert: () -> Unit,
    onSwapClick: () -> Unit
) {
    val badgeColor = when (report.riskLevel) {
        RiskLevel.SAFE -> NeonMint
        RiskLevel.CAUTION -> WarnAmber
        RiskLevel.ELEVATED -> Color(0xFFF97316)
        RiskLevel.CRITICAL -> DangerRed
    }
    val market = report.market
    val chain = report.onChain

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, badgeColor.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${market?.symbol ?: "SPL TOKEN"} • ${market?.name ?: "Solana Mint"}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = report.mint,
                        fontFamily = FontFamily.Monospace,
                        color = TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(badgeColor.copy(alpha = 0.16f))
                        .border(1.dp, badgeColor, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${report.score}", color = badgeColor, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                        Text(report.riskLevel.label, color = badgeColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (!parseNote.isNullOrBlank()) {
                Text(parseNote, color = NeonMint, fontSize = 11.sp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    modifier = Modifier.weight(1f),
                    label = "Price (CoinGecko)",
                    value = market?.priceUsd?.let { "$${PriceAlertEvaluator.formatSmart(it)}" } ?: "N/A",
                    sub = market?.priceChange24hPct?.let { "${if (it >= 0) "+" else ""}${"%.2f".format(it)}% (24h)" } ?: ""
                )
                MetricTile(
                    modifier = Modifier.weight(1f),
                    label = "DEX Liquidity",
                    value = market?.liquidityUsd?.let { formatCompactUsd(it) } ?: "N/A",
                    sub = market?.topPoolDex ?: (market?.sourceLabel ?: "Unindexed")
                )
                MetricTile(
                    modifier = Modifier.weight(1f),
                    label = "Top-10 RPC",
                    value = chain?.top10HolderPct?.let { "${"%.1f".format(it)}%" } ?: "N/A",
                    sub = if (chain?.isToken2022 == true) "Token-2022" else "SPL Token"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onArmAlert,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.AddAlert, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Set Push Alert")
                }
                Button(
                    onClick = onSwapClick,
                    colors = ButtonDefaults.buttonColors(containerColor = SolanaPurple, contentColor = Color.White),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Guarded Swap")
                }
            }
        }
    }
}

@Composable
private fun MetricTile(modifier: Modifier, label: String, value: String, sub: String) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceElevated)
            .padding(10.dp)
    ) {
        Text(label, color = TextMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(value, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
        if (sub.isNotBlank()) {
            Text(sub, color = NeonMint, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RiskFlagRow(flag: RiskFlag) {
    val color = when (flag.severity) {
        RiskLevel.SAFE -> NeonMint
        RiskLevel.CAUTION -> WarnAmber
        RiskLevel.ELEVATED -> Color(0xFFF97316)
        RiskLevel.CRITICAL -> DangerRed
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (flag.severity == RiskLevel.SAFE) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(flag.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    if (flag.deduction > 0) {
                        Text("-${flag.deduction}", color = color, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(flag.detail, color = TextMuted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun QrScanScreen(vm: MainViewModel) {
    val context = LocalContext.current
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasCameraPerm = it
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Scan Before You Buy (CameraX + Offline ZXing)", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(
            "Point your Seeker camera at any Solana Pay QR code, token mint QR, or DEX share QR. Zero Google Play Services required.",
            color = TextMuted,
            fontSize = 13.sp
        )

        if (hasCameraPerm) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, NeonMint.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
            ) {
                CameraQrScannerView(modifier = Modifier.fillMaxSize()) { decoded ->
                    try {
                        val vib = context.getSystemService(Vibrator::class.java)
                        vib?.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
                    } catch (_: Exception) {}
                    vm.scanInput(decoded, switchToRadar = true)
                }
            }
        } else {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = NeonMint, modifier = Modifier.size(56.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Camera Permission Needed", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("Grant camera access to decode Solana Pay & token mint QR codes live.", color = TextMuted, fontSize = 13.sp)
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonMint, contentColor = BgDeep)
                    ) {
                        Text("Enable Seeker Camera")
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertsScreen(state: MainUiState, vm: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Pocket Push Alerts", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Android WorkManager checks CoinGecko every 15 min", color = TextMuted, fontSize = 12.sp)
            }
            Button(
                onClick = { vm.runAlertsNow() },
                colors = ButtonDefaults.buttonColors(containerColor = NeonMint, contentColor = BgDeep)
            ) {
                Text("Check Now")
            }
        }

        if (state.alerts.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No active token alerts yet", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Scan any token on the Radar tab and tap 'Set Push Alert' to receive native Android notifications with a One-Tap Swap action.",
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.alerts, key = { it.id }) { alert ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${alert.symbol} • ${alert.condition.label}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    "Threshold: $${PriceAlertEvaluator.formatSmart(alert.threshold)}",
                                    color = NeonMint,
                                    fontSize = 13.sp
                                )
                                Text(
                                    alert.mint,
                                    color = TextMuted,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(checked = alert.enabled, onCheckedChange = { vm.toggleAlert(alert.id) })
                            IconButton(onClick = { vm.deleteAlert(alert.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = TextMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WalletSettingsScreen(state: MainUiState, vm: MainViewModel) {
    val context = LocalContext.current
    var cgKeyInput by remember(state.coinGeckoApiKey) { mutableStateOf(state.coinGeckoApiKey) }
    var rpcInput by remember(state.customRpcUrl) { mutableStateOf(state.customRpcUrl) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Solana Mobile Wallet Adapter (MWA)", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        state.mwaDiscovery?.statusText ?: "Checking installed MWA wallets...",
                        color = if (state.mwaDiscovery?.mwaWalletInstalled == true) NeonMint else TextMuted,
                        fontSize = 13.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                val launched = SolanaMwaBridge.launchMwaAssociateIntent(context)
                                if (!launched) vm.refreshMwaDiscovery()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SolanaPurple, contentColor = Color.White)
                        ) {
                            Text("Connect Seeker / MWA")
                        }
                        OutlinedButton(onClick = { vm.refreshMwaDiscovery() }) {
                            Text("Re-Detect")
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("CoinGecko Analyst API & Solana RPC", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        "Optional: paste a CoinGecko Pro/Analyst API key (x-cg-pro-api-key) for higher rate limits; leave blank to use live public CoinGecko Onchain endpoints.",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = cgKeyInput,
                        onValueChange = { cgKeyInput = it },
                        label = { Text("CoinGecko Pro/Analyst API Key (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = rpcInput,
                        onValueChange = { rpcInput = it },
                        label = { Text("Custom Solana Mainnet RPC URL (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { vm.saveSettings(cgKeyInput, rpcInput) },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonMint, contentColor = BgDeep)
                    ) {
                        Text("Save Settings")
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAlertDialog(
    report: TokenAuditReport,
    onDismiss: () -> Unit,
    onConfirm: (AlertCondition, Double) -> Unit
) {
    var selectedCondition by remember { mutableStateOf(AlertCondition.PRICE_ABOVE) }
    val defaultThreshold = remember(report) {
        val p = report.market?.priceUsd ?: 1.0
        PriceAlertEvaluator.formatSmart(p * 1.05).replace(",", "")
    }
    var thresholdText by remember { mutableStateOf(defaultThreshold) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Arm Push Alert (${report.market?.symbol ?: report.mint.take(6)})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AlertCondition.entries.forEach { cond ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selectedCondition == cond) SurfaceElevated else Color.Transparent)
                            .clickable {
                                selectedCondition = cond
                                thresholdText = when (cond) {
                                    AlertCondition.PRICE_ABOVE -> PriceAlertEvaluator.formatSmart((report.market?.priceUsd ?: 1.0) * 1.05).replace(",", "")
                                    AlertCondition.PRICE_BELOW -> PriceAlertEvaluator.formatSmart((report.market?.priceUsd ?: 1.0) * 0.95).replace(",", "")
                                    AlertCondition.LIQUIDITY_BELOW -> ((report.market?.liquidityUsd ?: 50_000.0) * 0.7).toLong().toString()
                                }
                            }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(if (selectedCondition == cond) NeonMint else TextMuted)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(cond.label, fontSize = 13.sp)
                    }
                }
                OutlinedTextField(
                    value = thresholdText,
                    onValueChange = { thresholdText = it },
                    label = { Text("Threshold (USD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val v = thresholdText.trim().toDoubleOrNull() ?: 0.0
                    onConfirm(selectedCondition, v)
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonMint, contentColor = BgDeep)
            ) { Text("Arm Alert") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun formatCompactUsd(amount: Double): String = when {
    amount >= 1_000_000_000.0 -> "$${"%.2f".format(amount / 1_000_000_000.0)}B"
    amount >= 1_000_000.0 -> "$${"%.2f".format(amount / 1_000_000.0)}M"
    amount >= 1_000.0 -> "$${"%.1f".format(amount / 1_000.0)}K"
    else -> "$${"%.0f".format(amount)}"
}
