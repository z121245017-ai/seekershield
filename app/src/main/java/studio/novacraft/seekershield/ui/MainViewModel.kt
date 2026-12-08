package studio.novacraft.seekershield.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import studio.novacraft.seekershield.data.CoinGeckoClient
import studio.novacraft.seekershield.data.SolanaRpcClient
import studio.novacraft.seekershield.data.WatchlistStore
import studio.novacraft.seekershield.domain.AlertCondition
import studio.novacraft.seekershield.domain.PriceAlertEvaluator
import studio.novacraft.seekershield.domain.PriceAlertRule
import studio.novacraft.seekershield.domain.SolanaPresets
import studio.novacraft.seekershield.domain.SolanaUriParser
import studio.novacraft.seekershield.domain.TokenAuditReport
import studio.novacraft.seekershield.domain.TokenRiskEngine
import studio.novacraft.seekershield.wallet.MwaDiscoveryResult
import studio.novacraft.seekershield.wallet.SolanaMwaBridge
import studio.novacraft.seekershield.worker.PriceAlertWorker
import java.util.UUID

data class MainUiState(
    val selectedTab: Int = 0,
    val inputText: String = "",
    val isLoading: Boolean = false,
    val currentReport: TokenAuditReport? = null,
    val parseNote: String? = null,
    val alerts: List<PriceAlertRule> = emptyList(),
    val recentMints: List<String> = emptyList(),
    val coinGeckoApiKey: String = "",
    val customRpcUrl: String = "",
    val mwaDiscovery: MwaDiscoveryResult? = null,
    val toastMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val store = WatchlistStore(application)
    private val cgClient = CoinGeckoClient()
    private val rpcClient = SolanaRpcClient()

    private val _ui = MutableStateFlow(
        MainUiState(
            alerts = store.getAlerts(),
            recentMints = store.getRecentMints(),
            coinGeckoApiKey = store.getCoinGeckoApiKey(),
            customRpcUrl = store.getCustomRpcUrl(),
            mwaDiscovery = SolanaMwaBridge.discoverLocalWallets(application)
        )
    )
    val ui: StateFlow<MainUiState> = _ui.asStateFlow()

    init {
        PriceAlertWorker.schedule(application)
        // Auto-scan JUP on cold start so judges immediately see real mainnet data
        scanInput(SolanaPresets.featured.first().mint)
    }

    fun selectTab(index: Int) {
        _ui.update { it.copy(selectedTab = index, toastMessage = null) }
    }

    fun updateInput(text: String) {
        _ui.update { it.copy(inputText = text) }
    }

    fun clearToast() {
        _ui.update { it.copy(toastMessage = null) }
    }

    fun scanInput(raw: String, switchToRadar: Boolean = true) {
        val parsed = SolanaUriParser.parse(raw)
        if (parsed == null) {
            _ui.update {
                it.copy(
                    toastMessage = "No valid Solana mint or Solana Pay URI found",
                    parseNote = null
                )
            }
            return
        }

        _ui.update {
            it.copy(
                selectedTab = if (switchToRadar) 0 else it.selectedTab,
                inputText = parsed.mint,
                isLoading = true,
                parseNote = "Parsed via ${parsed.sourceFormat}" +
                    (parsed.suggestedAmount?.let { amt -> " • Suggested amount: $amt" } ?: ""),
                toastMessage = null
            )
        }

        viewModelScope.launch {
            val apiKey = store.getCoinGeckoApiKey()
            val rpcUrl = store.getCustomRpcUrl()

            val marketDef = async { cgClient.fetchSolanaToken(parsed.mint, apiKey) }
            val rpcDef = async { rpcClient.fetchMintTelemetry(parsed.mint, rpcUrl) }

            val market = marketDef.await()
            val onChain = rpcDef.await()

            val report = TokenRiskEngine.evaluate(
                mint = parsed.mint,
                market = market,
                onChain = onChain,
                errorNote = if (market == null && onChain == null) {
                    "Both CoinGecko and Solana RPC failed — check network connection."
                } else null
            )

            store.recordRecentMint(parsed.mint)
            _ui.update {
                it.copy(
                    isLoading = false,
                    currentReport = report,
                    recentMints = store.getRecentMints()
                )
            }
        }
    }

    fun addAlert(mint: String, symbol: String, condition: AlertCondition, threshold: Double) {
        if (threshold <= 0.0) {
            _ui.update { it.copy(toastMessage = "Threshold must be greater than 0") }
            return
        }
        val rule = PriceAlertRule(
            id = UUID.randomUUID().toString(),
            mint = mint,
            symbol = symbol.ifBlank { mint.take(6) },
            condition = condition,
            threshold = threshold,
            enabled = true
        )
        val updated = listOf(rule) + store.getAlerts()
        store.saveAlerts(updated)
        PriceAlertWorker.schedule(getApplication())
        _ui.update {
            it.copy(
                alerts = updated,
                toastMessage = "Alert armed for ${rule.symbol} (${condition.label})"
            )
        }
    }

    fun toggleAlert(id: String) {
        val updated = store.getAlerts().map {
            if (it.id == id) it.copy(enabled = !it.enabled) else it
        }
        store.saveAlerts(updated)
        _ui.update { it.copy(alerts = updated) }
    }

    fun deleteAlert(id: String) {
        val updated = store.getAlerts().filterNot { it.id == id }
        store.saveAlerts(updated)
        _ui.update { it.copy(alerts = updated) }
    }

    fun runAlertsNow() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val alerts = store.getAlerts().toMutableList()
            if (alerts.none { it.enabled }) {
                _ui.update { it.copy(toastMessage = "Add an active alert first") }
                return@launch
            }
            val apiKey = store.getCoinGeckoApiKey()
            val now = System.currentTimeMillis()
            var triggeredCount = 0
            for (i in alerts.indices) {
                val rule = alerts[i]
                if (!rule.enabled) continue
                val market = cgClient.fetchSolanaToken(rule.mint, apiKey) ?: continue
                if (PriceAlertEvaluator.shouldTrigger(rule, market, now, cooldownMs = 0L)) {
                    val body = PriceAlertEvaluator.describeTrigger(rule, market)
                    PriceAlertWorker.postAlertNotification(app, rule.id.hashCode(), rule.symbol, body, rule.mint)
                    alerts[i] = rule.copy(lastTriggeredAtMs = now)
                    triggeredCount++
                }
            }
            store.saveAlerts(alerts)
            _ui.update {
                it.copy(
                    alerts = alerts,
                    toastMessage = if (triggeredCount > 0) {
                        "$triggeredCount live alert(s) triggered — check system notification tray!"
                    } else {
                        "Checked live CoinGecko prices: no thresholds crossed yet."
                    }
                )
            }
        }
    }

    fun saveSettings(cgKey: String, rpcUrl: String) {
        store.setCoinGeckoApiKey(cgKey)
        store.setCustomRpcUrl(rpcUrl)
        _ui.update {
            it.copy(
                coinGeckoApiKey = store.getCoinGeckoApiKey(),
                customRpcUrl = store.getCustomRpcUrl(),
                toastMessage = "Saved API & RPC settings"
            )
        }
    }

    fun refreshMwaDiscovery() {
        val res = SolanaMwaBridge.discoverLocalWallets(getApplication())
        _ui.update { it.copy(mwaDiscovery = res) }
    }
}
