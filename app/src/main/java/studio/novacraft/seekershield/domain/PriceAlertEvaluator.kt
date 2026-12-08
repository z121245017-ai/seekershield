package studio.novacraft.seekershield.domain

object PriceAlertEvaluator {
    const val DEFAULT_COOLDOWN_MS = 15 * 60 * 1000L // 15 minutes

    fun shouldTrigger(
        rule: PriceAlertRule,
        market: MarketSnapshot,
        nowMs: Long,
        cooldownMs: Long = DEFAULT_COOLDOWN_MS
    ): Boolean {
        if (!rule.enabled) return false
        if (rule.lastTriggeredAtMs > 0L && (nowMs - rule.lastTriggeredAtMs) < cooldownMs) {
            return false
        }
        return when (rule.condition) {
            AlertCondition.PRICE_ABOVE -> (market.priceUsd ?: return false) >= rule.threshold
            AlertCondition.PRICE_BELOW -> (market.priceUsd ?: return false) <= rule.threshold
            AlertCondition.LIQUIDITY_BELOW -> (market.liquidityUsd ?: return false) <= rule.threshold
        }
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
        else -> "%.8f".format(value)
    }
}
