package com.warrio.app.ui

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import com.warrio.app.ui.customer.CurrentDayState
import com.warrio.app.ui.customer.WalletProductUiModel
import com.warrio.app.ui.customer.millisUntilNextDay
import com.warrio.app.ui.customer.warrantyExpiryLabel
import java.text.SimpleDateFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrentDayTest {
    @Test
    fun openScreenIsInvalidatedWhenDateAdvancesAndWhenResumingLater() {
        var clock = date("2025-01-01 23:59:59")
        val state = CurrentDayState { clock }
        val product = WalletProductUiModel("product", "Washer", "Brand", "", "", "2024-01-01", 12)
        val observer = SnapshotStateObserver { it() }
        var invalidated = false
        observer.start()
        try {
            observer.observeReads(Unit, { invalidated = true }) {
                assertEquals("Warranty expires today", warrantyExpiryLabel(product, state.nowMillis))
            }
            assertEquals(1_000L, millisUntilNextDay(state.nowMillis))
            clock = date("2025-01-02 00:00:00")
            state.refresh()
            Snapshot.sendApplyNotifications()
            assertTrue(invalidated)
            assertEquals("Warranty expired", warrantyExpiryLabel(product, state.nowMillis))

            clock = date("2025-01-04 10:00:00")
            state.refresh()
            assertEquals(clock, state.nowMillis)
            assertEquals("Warranty expired", warrantyExpiryLabel(product, state.nowMillis))
        } finally {
            observer.stop()
            observer.clear()
        }
    }

    private fun date(value: String): Long =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).parse(value)!!.time
}
