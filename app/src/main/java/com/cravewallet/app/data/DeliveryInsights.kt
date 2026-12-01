package com.cravewallet.app.data

import java.math.BigDecimal
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Delivery spending in one calendar week, Monday to Sunday (US20). */
data class WeeklyTotal(val weekStart: LocalDate, val total: BigDecimal)

/** Rules for the delivery screen that do not depend on Compose. Flutter applies the same rules. */
object DeliveryInsights {

    /** Delivery places that come up most often in Lima (US18). */
    val merchants = listOf(
        "Bembos", "Burger King", "Chili's", "China Wok", "Domino's Pizza", "Dunkin'",
        "Edo Sushi Bar", "KFC", "La Lucha Sanguchería", "Madam Tusan", "McDonald's",
        "Mr. Sushi", "Norky's", "Papa John's", "Pardos Chicken", "Pizza Hut", "Popeyes",
        "Roky's", "Starbucks", "Tanta", "Tambo", "Mass",
    )

    /**
     * Catalog places that contain what the user typed, ignoring case and accents.
     * With nothing typed, the first [limit] places are offered so the user can pick one without writing.
     * A place that is already typed exactly is not suggested again.
     */
    fun searchMerchants(query: String, limit: Int = 8): List<String> {
        val q = fold(query.trim())
        if (q.isEmpty()) return merchants.take(limit)
        return merchants.filter { fold(it).contains(q) && fold(it) != q }.take(limit)
    }

    fun fold(value: String): String =
        Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    fun weekStartOf(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Totals for the [weeks] weeks that end with the week of [reference], oldest first. Empty weeks total zero. */
    fun weeklyTotals(expenses: Collection<DeliveryExpenseRecord>, reference: LocalDate, weeks: Int = 4): List<WeeklyTotal> {
        val last = weekStartOf(reference)
        val starts = (weeks - 1 downTo 0).map { last.minusWeeks(it.toLong()) }
        val totals = starts.associateWith { BigDecimal.ZERO }.toMutableMap()
        expenses.distinctBy { it.id }.forEach { expense ->
            val start = weekStartOf(expense.date)
            totals[start]?.let { totals[start] = it + expense.amount }
        }
        return starts.map { WeeklyTotal(it, totals.getValue(it)) }
    }

    /** The comparison is meaningful once at least two weeks have spending (US20, scenario 1). */
    fun hasWeeklyComparison(totals: List<WeeklyTotal>): Boolean = totals.count { it.total.signum() > 0 } >= 2

    /** True from 80 % of a positive monthly limit (US38). Exceeding the limit is reported separately. */
    fun nearLimit(spent: BigDecimal, limit: BigDecimal?): Boolean =
        limit != null && limit.signum() > 0 && spent.multiply(BigDecimal(5)) >= limit.multiply(BigDecimal(4))
}
