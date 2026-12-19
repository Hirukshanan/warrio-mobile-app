package com.warrio.app.ui.retailer

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WarrantyQrScanStateTest {
    @Test
    fun ignoresDuplicateLaunchesAndClearsPreviousIdOnRescan() = runBlocking {
        val pending = CompletableDeferred<WarrantyQrScanResult>()
        var launches = 0
        val state = WarrantyQrScanState(this) {
            launches++
            if (launches == 1) pending.await() else WarrantyQrScanResult.Cancelled
        }
        state.start()
        state.start()
        yield()
        assertTrue(state.scanning)
        assertEquals(1, launches)
        val scanned = WarrantyQrScanResult.Scanned("12345678-abcd-4abc-8def-123456789abc")
        pending.complete(scanned)
        yield()
        assertEquals(scanned, state.result)
        state.start()
        assertNull(state.result)
        yield()
        assertEquals(WarrantyQrScanResult.Cancelled, state.result)
        assertFalse(state.scanning)
    }

    @Test
    fun allowsRetryAfterDismissalInvalidCodeAndScannerFailure() = runBlocking {
        val results = listOf(
            WarrantyQrScanResult.Cancelled,
            WarrantyQrScanResult.Invalid,
            WarrantyQrScanResult.Failed,
            WarrantyQrScanResult.Scanned("12345678-abcd-4abc-8def-123456789abc"),
        )
        val responses = results.iterator()
        val state = WarrantyQrScanState(this) { responses.next() }
        for (expected in results) {
            state.start()
            yield()
            assertFalse(state.scanning)
            assertEquals(expected, state.result)
        }
    }
}
