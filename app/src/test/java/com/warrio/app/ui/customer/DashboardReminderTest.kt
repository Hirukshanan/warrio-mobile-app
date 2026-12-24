package com.warrio.app.ui.customer

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import java.text.SimpleDateFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardReminderTest {
    @Test
    fun remindersIncludeTodayAndThirtyDaysButExcludeExpiredAndLaterDates() {
        val products = listOf(
            product("outside", "2024-02-01"),
            product("thirty", "2024-01-31"),
            product("expired", "2023-12-31"),
            product("tomorrow", "2024-01-02"),
            product("today", "2024-01-01"),
            product("invalid", "not a date"),
            product("no-warranty", "2025-01-01").copy(warrantyMonths = 0),
        )

        val reminders = upcomingWarrantyExpiries(products, date("2025-01-01 12:00:00"))

        assertEquals(listOf("today", "tomorrow", "thirty"), reminders.map { it.first.id })
        assertEquals(listOf(0L, 1L, 30L), reminders.map { it.second })
        assertEquals("expires today", warrantyReminderLabel(reminders[0].second))
        assertEquals("expires in 1 day", warrantyReminderLabel(reminders[1].second))
        assertEquals("expires in 30 days", warrantyReminderLabel(reminders[2].second))
    }

    @Test
    fun openDashboardRemovesExpiredReminderAndIncludesNewThirtyDayReminder() {
        var clock = date("2025-01-01 23:59:59")
        val state = CurrentDayState { clock }
        val products = listOf(product("today", "2024-01-01"), product("next", "2024-02-01"))
        val observer = SnapshotStateObserver { it() }
        var invalidated = false
        observer.start()
        try {
            observer.observeReads(Unit, { invalidated = true }) {
                assertEquals(listOf("today"), upcomingWarrantyExpiries(products, state.nowMillis)
                    .map { it.first.id })
            }
            clock = date("2025-01-02 00:00:00")
            state.refresh()
            Snapshot.sendApplyNotifications()

            assertTrue(invalidated)
            assertEquals(listOf("next" to 30L), upcomingWarrantyExpiries(products, state.nowMillis)
                .map { it.first.id to it.second })

            // The same state refresh is used when returning to the app after several days.
            clock = date("2025-02-02 12:00:00")
            state.refresh()
            assertTrue(upcomingWarrantyExpiries(products, state.nowMillis).isEmpty())
        } finally {
            observer.stop()
            observer.clear()
        }
    }

    private fun product(id: String, purchaseDate: String) =
        WalletProductUiModel(id, id, "Test brand", "", "", purchaseDate, 12)

    private fun date(value: String): Long =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).parse(value)!!.time
}
