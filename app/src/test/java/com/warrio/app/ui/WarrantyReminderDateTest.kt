package com.warrio.app.ui

import java.text.SimpleDateFormat
import java.util.Locale
import com.warrio.app.ui.customer.warrantyDaysUntilExpiry
import org.junit.Assert.assertEquals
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

    private fun date(value: String): Long =
        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(value)!!.time
}
