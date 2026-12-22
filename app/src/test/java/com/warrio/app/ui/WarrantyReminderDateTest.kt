package com.warrio.app.ui

import java.text.SimpleDateFormat
import java.util.Locale
import com.warrio.app.ui.customer.warrantyDaysUntilExpiry
import com.warrio.app.ui.customer.warrantyExpiryLabel
import com.warrio.app.ui.customer.WalletProductUiModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WarrantyReminderDateTest {
    @Test
    fun expiryYesterdayIsExcludedByNegativeCalendarDayCount() {
        assertEquals(-1L, warrantyDaysUntilExpiry("2024-01-01", 12, date("2025-01-02")))
    }

    @Test
    fun expiryTodayHasZeroCalendarDaysRemaining() {
        assertEquals(0L, warrantyDaysUntilExpiry("2024-01-01", 12, date("2025-01-01")))
    }

    @Test
    fun expiryAtThirtyDayCutoffIsIncluded() {
        assertEquals(30L, warrantyDaysUntilExpiry("2024-01-01", 12, date("2024-12-02")))
    }

    @Test
    fun expiryLabelDistinguishesTodayFromYesterdayAndIgnoresUnknownTerms() {
        val product = WalletProductUiModel("product", "Washer", "Brand", "", "", "2024-01-01", 12)
        assertEquals("Warranty expired", warrantyExpiryLabel(product, date("2025-01-02")))
        assertEquals("Warranty expires today", warrantyExpiryLabel(product, date("2025-01-01")))
        assertNull(warrantyExpiryLabel(product, date("2024-12-31")))
        assertNull(warrantyExpiryLabel(product.copy(warrantyMonths = 0), date("2025-01-02")))
        assertNull(warrantyExpiryLabel(product.copy(purchaseDate = "unknown"), date("2025-01-02")))
    }

    private fun date(value: String): Long =
        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(value)!!.time
}
