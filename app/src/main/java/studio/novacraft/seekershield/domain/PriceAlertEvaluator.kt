package studio.novacraft.seekershield.domain

import java.math.BigDecimal

object PriceAlertEvaluator {
    const val DEFAULT_COOLDOWN_MS = 15 * 60 * 1000L // 15 minutes

    internal fun valueFor(rule: PriceAlertRule, market: MarketSnapshot): Double? {
        if (market.mint != rule.mint) return null
        val value = when (rule.condition) {
            AlertCondition.PRICE_ABOVE, AlertCondition.PRICE_BELOW -> market.priceUsd
            AlertCondition.LIQUIDITY_BELOW -> market.liquidityUsd
        }
        return value?.takeIf { it.isFinite() && it >= 0 }
    }

    fun shouldTrigger(
        rule: PriceAlertRule,
        market: MarketSnapshot,
        nowMs: Long,
        cooldownMs: Long = DEFAULT_COOLDOWN_MS
    ): Boolean {
        if (!rule.enabled || !rule.threshold.isFinite() || rule.threshold <= 0) return false
        if (nowMs < 0 || cooldownMs < 0 || rule.lastTriggeredAtMs < 0) return false
        val elapsed = nowMs - rule.lastTriggeredAtMs
        if (rule.lastTriggeredAtMs > 0 && elapsed in 0 until cooldownMs) return false
        // A wall-clock rollback must not suppress alerts until the old timestamp is reached.
        val value = valueFor(rule, market) ?: return false
        return when (rule.condition) {
            AlertCondition.PRICE_ABOVE -> value >= rule.threshold
            AlertCondition.PRICE_BELOW, AlertCondition.LIQUIDITY_BELOW -> value <= rule.threshold
        }
    }

    // Editable text must round-trip independently of grouping and decimal separators.
    internal fun suggestedThreshold(market: MarketSnapshot?, condition: AlertCondition): String {
        val price = market?.priceUsd?.takeIf { it.isFinite() && it > 0 } ?: 1.0
        val liquidity = market?.liquidityUsd?.takeIf { it.isFinite() && it > 0 } ?: 50_000.0
        val amount = when (condition) {
            AlertCondition.PRICE_ABOVE -> BigDecimal.valueOf(price) * BigDecimal("1.05")
            AlertCondition.PRICE_BELOW -> BigDecimal.valueOf(price) * BigDecimal("0.95")
            AlertCondition.LIQUIDITY_BELOW -> BigDecimal.valueOf(liquidity) * BigDecimal("0.7")
        }
        if (!amount.toDouble().isFinite() || amount.toDouble() == 0.0) return ""
        return amount.stripTrailingZeros().toPlainString()
    }

    fun describeTrigger(rule: PriceAlertRule, market: MarketSnapshot): String {
        return when (rule.condition) {
            AlertCondition.PRICE_ABOVE ->
                "${rule.symbol} crossed above $${formatSmart(rule.threshold)} (now $${formatSmart(market.priceUsd ?: 0.0)})"
            AlertCondition.PRICE_BELOW ->
                "${rule.symbol} dropped below $${formatSmart(rule.threshold)} (now $${formatSmart(market.priceUsd ?: 0.0)})"
            AlertCondition.LIQUIDITY_BELOW ->
                "${rule.symbol} liquidity fell below $${"%,.0f".format(rule.threshold)} (now $${"%,.0f".format(market.liquidityUsd ?: 0.0)})"
        }
    }

    fun formatSmart(value: Double): String = when {
        value >= 1000.0 -> "%,.2f".format(value)
        value >= 1.0 -> "%.4f".format(value)
        value >= 0.01 -> "%.5f".format(value)
        value > 0 && value < 1e-8 -> "%.4g".format(value)
        else -> "%.8f".format(value)
    }
}
