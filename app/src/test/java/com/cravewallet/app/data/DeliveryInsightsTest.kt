package com.cravewallet.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class DeliveryInsightsTest {
    private fun expense(id: String, amount: String, date: LocalDate) =
        DeliveryExpenseRecord(id, "Shop", BigDecimal(amount), "Food", date)

    @Test fun merchantSearchIgnoresCaseAndAccents() {
        assertEquals(listOf("La Lucha Sanguchería"), DeliveryInsights.searchMerchants("SANGUCHERIA"))
        assertTrue(DeliveryInsights.searchMerchants("pizza").containsAll(listOf("Domino's Pizza", "Pizza Hut")))
    }

    @Test fun emptyQueryOffersFrequentPlacesAndExactMatchIsNotRepeated() {
        assertEquals(8, DeliveryInsights.searchMerchants("").size)
        assertTrue(DeliveryInsights.searchMerchants("kfc").isEmpty())
        assertTrue(DeliveryInsights.searchMerchants("zzz").isEmpty())
    }

    @Test fun weeklyTotalsCoverFourMondayWeeksIncludingThePreviousMonth() {
        // Wednesday 2 December 2026; its week starts on Monday 30 November.
        val reference = LocalDate.of(2026, 12, 2)
        val totals = DeliveryInsights.weeklyTotals(
            listOf(
                expense("a", "10.50", LocalDate.of(2026, 11, 30)),
                expense("b", "4.50", LocalDate.of(2026, 12, 2)),
                expense("c", "20.00", LocalDate.of(2026, 11, 10)),
                expense("d", "99.00", LocalDate.of(2026, 11, 8)), // outside the four weeks
                expense("a", "10.50", LocalDate.of(2026, 11, 30)), // same record loaded twice
            ),
            reference,
        )
        assertEquals(listOf(9, 16, 23, 30).map { LocalDate.of(2026, 11, it) }, totals.map { it.weekStart })
        assertEquals(listOf("20.00", "0", "0", "15.00").map(::BigDecimal), totals.map { it.total })
        assertTrue(DeliveryInsights.hasWeeklyComparison(totals))
    }

    @Test fun comparisonNeedsSpendingInTwoWeeks() {
        val totals = DeliveryInsights.weeklyTotals(listOf(expense("a", "5", LocalDate.of(2026, 12, 1))), LocalDate.of(2026, 12, 2))
        assertFalse(DeliveryInsights.hasWeeklyComparison(totals))
    }

    @Test fun nearLimitStartsAtEightyPercent() {
        val limit = BigDecimal("100.00")
        assertFalse(DeliveryInsights.nearLimit(BigDecimal("79.99"), limit))
        assertTrue(DeliveryInsights.nearLimit(BigDecimal("80.00"), limit))
        assertTrue(DeliveryInsights.nearLimit(BigDecimal("120.00"), limit))
        assertFalse(DeliveryInsights.nearLimit(BigDecimal("80.00"), null))
        assertFalse(DeliveryInsights.nearLimit(BigDecimal("1.00"), BigDecimal.ZERO))
    }
}
