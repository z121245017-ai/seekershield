package studio.novacraft.seekershield.data

import android.content.Context
import studio.novacraft.seekershield.domain.PriceAlertRule

class WatchlistStore(context: Context) {
    private val prefs = context.getSharedPreferences("seekershield_prefs", Context.MODE_PRIVATE)

    private fun readString(key: String): String? = prefs.all[key] as? String

    fun getCoinGeckoApiKey(): String = readString("cg_api_key").orEmpty()
    fun setCoinGeckoApiKey(key: String) {
        prefs.edit().putString("cg_api_key", key.trim()).apply()
    }

    fun getCustomRpcUrl(): String = readString("custom_rpc").orEmpty()
    fun setCustomRpcUrl(url: String) {
        prefs.edit().putString("custom_rpc", url.trim()).apply()
    }

    fun getConnectedWalletLabel(): String = readString("wallet_label").orEmpty()
    fun setConnectedWalletLabel(label: String) {
        prefs.edit().putString("wallet_label", label).apply()
    }

    internal val cache = WatchlistCache(
        read = ::readString,
        write = { key, value -> prefs.edit().putString(key, value).apply() }
    )

    fun getAlerts() = cache.getAlerts()
    fun updateAlerts(transform: (List<PriceAlertRule>) -> List<PriceAlertRule>) = cache.updateAlerts(transform)
    fun getRecentMints() = cache.getRecentMints()
    fun recordRecentMint(mint: String) = cache.recordRecentMint(mint)
}
