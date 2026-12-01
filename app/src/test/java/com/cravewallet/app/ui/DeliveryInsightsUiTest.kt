package com.cravewallet.app.ui

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.cravewallet.app.data.WeeklyTotal
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en")
class DeliveryInsightsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun pickingASuggestionFillsTheMerchant() {
        var picked: String? = null
        compose.setContent { MaterialTheme { MerchantSuggestions("pard", enabled = true) { picked = it } } }
        compose.onNodeWithTag("delivery-suggestion-Pardos Chicken").performClick()
        compose.runOnIdle { assertEquals("Pardos Chicken", picked) }
    }

    @Test fun weeklyCardAsksForMoreDataWithOnlyOneWeekOfSpending() {
        val weeks = listOf(9, 16, 23, 30).map { WeeklyTotal(LocalDate.of(2026, 11, it), BigDecimal.ZERO) }
            .toMutableList().also { it[3] = it[3].copy(total = BigDecimal("15.00")) }
        compose.setContent { MaterialTheme { WeeklyTrendCard(weeks) } }
        compose.onNodeWithText("Last four weeks").assertIsDisplayed()
        compose.onNodeWithText("Log expenses in at least two different weeks to compare them.").assertIsDisplayed()
    }

    @Test fun weeklyCardComparesWeeksWithSpending() {
        val weeks = listOf(
            WeeklyTotal(LocalDate.of(2026, 11, 9), BigDecimal("20.00")),
            WeeklyTotal(LocalDate.of(2026, 11, 16), BigDecimal.ZERO),
            WeeklyTotal(LocalDate.of(2026, 11, 23), BigDecimal.ZERO),
            WeeklyTotal(LocalDate.of(2026, 11, 30), BigDecimal("15.00")),
        )
        compose.setContent { MaterialTheme { WeeklyTrendCard(weeks) } }
        compose.onAllNodesWithText("Week of", substring = true).assertCountEquals(4)
        compose.onNodeWithText("Log expenses in at least two different weeks to compare them.").assertDoesNotExist()
    }
}
