package com.warrio.app.ui.retailer

import com.warrio.app.data.CoverageStatus
import com.warrio.app.data.WarrantyVerification
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WarrantyQrScanStateTest {
    private val id = "12345678-abcd-4abc-8def-123456789abc"
    private val warranty = WarrantyVerification(
        id, "Washer", "Example", "2025-01-01", 12, "2026-01-01", CoverageStatus.EXPIRED,
    )

    @Test
    fun ignoresDuplicateLaunchesAndClearsPreviousIdOnRescan() = runBlocking {
        val pending = CompletableDeferred<WarrantyQrScanResult>()
        var launches = 0
        val model = WarrantyVerificationViewModel(this) { warranty }
        val state = WarrantyQrScanState(this, model) {
            launches++
            if (launches == 1) pending.await() else WarrantyQrScanResult.Cancelled
        }
        state.start()
        state.start()
        yield()
        assertTrue(state.scanning)
        assertEquals(1, launches)
        val scanned = WarrantyQrScanResult.Scanned(id)
        pending.complete(scanned)
        yield()
        assertEquals(scanned, state.result)
        yield()
        assertEquals(VerificationState.Success(warranty), model.state)
        state.start()
        assertNull(state.result)
        assertEquals(VerificationState.Idle, model.state)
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
            WarrantyQrScanResult.Scanned(id),
        )
        val responses = results.iterator()
        val calls = mutableListOf<String>()
        val model = WarrantyVerificationViewModel(this) { calls.add(it); warranty }
        val state = WarrantyQrScanState(this, model) { responses.next() }
        for (expected in results) {
            state.start()
            yield()
            assertFalse(state.scanning)
            assertEquals(expected, state.result)
            if (expected !is WarrantyQrScanResult.Scanned) assertEquals(VerificationState.Idle, model.state)
        }
        yield()
        assertEquals(listOf(id), calls)
    }

    @Test
    fun retryUsesTheSameIdWithoutOpeningTheCameraAgain() = runBlocking {
        var scans = 0
        val calls = mutableListOf<String>()
        val model = WarrantyVerificationViewModel(this) {
            calls.add(it)
            if (calls.size == 1) throw IOException("offline")
            warranty
        }
        val state = WarrantyQrScanState(this, model) {
            scans++
            WarrantyQrScanResult.Scanned(id)
        }
        state.start()
        yield()
        assertEquals(VerificationState.Loading(id), model.state)
        yield()
        assertEquals(VerificationState.Failure(id, VerificationError.RETRY), model.state)
        model.retry()
        yield()
        assertEquals(VerificationState.Success(warranty), model.state)
        assertEquals(listOf(id, id), calls)
        assertEquals(1, scans)
    }

    @Test(timeout = 5000)
    fun cancelledRescanCannotRestoreEarlierCoverage() = runBlocking {
        val pending = CompletableDeferred<Unit>()
        val model = WarrantyVerificationViewModel(this) {
            withContext(NonCancellable) { pending.await() }
            warranty
        }
        val scans = listOf(WarrantyQrScanResult.Scanned(id), WarrantyQrScanResult.Cancelled).iterator()
        val state = WarrantyQrScanState(this, model) { scans.next() }
        state.start()
        yield()
        yield()
        state.start()
        pending.complete(Unit)
        yield()
        assertEquals(WarrantyQrScanResult.Cancelled, state.result)
        assertEquals(VerificationState.Idle, model.state)
    }
}
