package studio.novacraft.seekershield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.novacraft.seekershield.domain.AlertCondition
import studio.novacraft.seekershield.domain.MarketSnapshot
import studio.novacraft.seekershield.domain.PriceAlertEvaluator
import studio.novacraft.seekershield.domain.PriceAlertRule
import java.util.Locale

class AlertBoundaryTest {
    private val market = MarketSnapshot("mint", "X", "X", 2.0, null, 5.0, null, null, null, null, "test", 1L)
    private val rule = PriceAlertRule("one", "mint", "X", AlertCondition.PRICE_ABOVE, 2.0)

    @Test
    fun eachConditionIncludesEqualityAndUsesItsOwnMetric() {
        for (condition in AlertCondition.entries) {
            val liquidity = condition == AlertCondition.LIQUIDITY_BELOW
            val atLimit = rule.copy(condition = condition, threshold = if (liquidity) 5.0 else 2.0)
            assertTrue(PriceAlertEvaluator.shouldTrigger(atLimit, market, 1))
            val missing = if (liquidity) market.copy(liquidityUsd = null) else market.copy(priceUsd = null)
            assertFalse(PriceAlertEvaluator.shouldTrigger(atLimit, missing, 1))
        }
    }

    @Test
    fun rejectsDisabledForeignAndBadThresholds() {
        assertFalse(PriceAlertEvaluator.shouldTrigger(rule.copy(enabled = false), market, 1))
        assertFalse(PriceAlertEvaluator.shouldTrigger(rule.copy(mint = "another"), market, 1))
        for (threshold in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertFalse(PriceAlertEvaluator.shouldTrigger(rule.copy(threshold = threshold), market, 1))
        }
    }

    @Test
    fun badPricesAndReservesCannotFireEvenForBelowRules() {
        for (bad in listOf(-1.0, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY)) {
            val invalid = market.copy(priceUsd = bad, liquidityUsd = bad)
            for (condition in AlertCondition.entries) {
                assertFalse(PriceAlertEvaluator.shouldTrigger(rule.copy(condition = condition), invalid, 1))
            }
        }
    }

    @Test
    fun cooldownEndsExactlyOnTimeAndManualCheckCanBypassIt() {
        val fired = rule.copy(lastTriggeredAtMs = 100)
        val end = 100 + PriceAlertEvaluator.DEFAULT_COOLDOWN_MS
        assertFalse(PriceAlertEvaluator.shouldTrigger(fired, market, end - 1))
        assertTrue(PriceAlertEvaluator.shouldTrigger(fired, market, end))
        assertTrue(PriceAlertEvaluator.shouldTrigger(fired, market, 100, cooldownMs = 0))
    }

    @Test
    fun clockRollbackDoesNotBlockChecksForever() {
        assertTrue(PriceAlertEvaluator.shouldTrigger(rule.copy(lastTriggeredAtMs = Long.MAX_VALUE), market, 2))
        assertFalse(PriceAlertEvaluator.shouldTrigger(rule, market, -1))
        assertFalse(PriceAlertEvaluator.shouldTrigger(rule, market, 2, cooldownMs = -1))
    }

    @Test
    fun thresholdTextPreservesTinyPricesAndDoesNotDependOnLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            val small = market.copy(priceUsd = 1e-12)
            assertEquals("0.00000000000105", PriceAlertEvaluator.suggestedThreshold(small, AlertCondition.PRICE_ABOVE))
            assertEquals("1.9", PriceAlertEvaluator.suggestedThreshold(market, AlertCondition.PRICE_BELOW))
            assertEquals("35000", PriceAlertEvaluator.suggestedThreshold(null, AlertCondition.LIQUIDITY_BELOW))
            assertEquals("3.5", PriceAlertEvaluator.suggestedThreshold(market, AlertCondition.LIQUIDITY_BELOW))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun invalidOrUnrepresentableDefaultsNeverBecomeInfiniteThresholds() {
        val above = AlertCondition.PRICE_ABOVE
        assertEquals("1.05", PriceAlertEvaluator.suggestedThreshold(market.copy(priceUsd = Double.NaN), above))
        assertEquals("", PriceAlertEvaluator.suggestedThreshold(market.copy(priceUsd = Double.MAX_VALUE), above))
        assertTrue(PriceAlertEvaluator.formatSmart(1e-12).contains("e-12"))
    }
}
