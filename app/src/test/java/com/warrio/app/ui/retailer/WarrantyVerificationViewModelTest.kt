package com.warrio.app.ui.retailer

import com.warrio.app.data.CoverageStatus
import com.warrio.app.data.WarrantyVerification
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class WarrantyVerificationViewModelTest {
    private val id = "12345678-abcd-4abc-8def-123456789abc"
    private val other = "22345678-abcd-4abc-8def-123456789abc"
    private val warranty = WarrantyVerification(
        id, "Washer", "Sample", "2026-01-01", 12, "2027-01-01", CoverageStatus.ACTIVE,
    )

    @Test
    fun duplicateRequestsAreIgnoredAndResetClearsTheResult() = runBlocking {
        val calls = mutableListOf<String>()
        val model = WarrantyVerificationViewModel(this) {
            calls.add(it)
            warranty
        }
        assertEquals(VerificationState.Idle, model.state)
        model.verify(id)
        model.verify(id)
        assertEquals(VerificationState.Loading(id), model.state)
        yield()
        assertEquals(listOf(id), calls)
        assertEquals(VerificationState.Success(warranty), model.state)
        model.reset()
        assertEquals(VerificationState.Idle, model.state)
    }

    @Test
    fun retriesOnlyTheFailedScanWithoutExposingExceptionDetails() = runBlocking {
        val calls = mutableListOf<String>()
        val model = WarrantyVerificationViewModel(this) {
            calls.add(it)
            if (calls.size == 1) throw IOException("internal details")
            warranty
        }
        model.verify(id)
        yield()
        assertEquals(VerificationState.Failure(id, VerificationError.RETRY), model.state)
        model.retry()
        yield()
        assertEquals(VerificationState.Success(warranty), model.state)
        model.verify("invalid code")
        model.retry()
        yield()
        assertEquals(VerificationState.Failure("", VerificationError.INVALID_ID), model.state)
        assertEquals(listOf(id, id), calls)
    }

    @Test(timeout = 5000)
    fun lateResultCannotReplaceANewerScan() = runBlocking {
        val pending = CompletableDeferred<Unit>()
        val model = WarrantyVerificationViewModel(this) {
            if (it == id) withContext(NonCancellable) { pending.await() }
            warranty.copy(warrantyId = it)
        }
        model.verify(id)
        yield()
        model.verify(other)
        yield()
        pending.complete(Unit)
        yield()
        assertEquals(VerificationState.Success(warranty.copy(warrantyId = other)), model.state)
    }

    @Test
    fun cancelledLookupReturnsToIdle() = runBlocking {
        val model = WarrantyVerificationViewModel(this) { throw CancellationException() }
        model.verify(id)
        yield()
        assertEquals(VerificationState.Idle, model.state)
    }

    @Test
    fun mapsCallableErrorsWithoutRevealingWhetherAnUnassignedWarrantyExists() {
        assertEquals(VerificationError.SIGN_IN_REQUIRED, verificationError("UNAUTHENTICATED"))
        assertEquals(VerificationError.ACCESS_DENIED, verificationError("PERMISSION_DENIED"))
        assertEquals(VerificationError.UNAVAILABLE, verificationError("NOT_FOUND"))
        assertEquals(VerificationError.INVALID_ID, verificationError("INVALID_ARGUMENT"))
        assertEquals(VerificationError.REVIEW_REQUIRED, verificationError("FAILED_PRECONDITION"))
        assertEquals(VerificationError.RETRY, verificationError("UNAVAILABLE"))
    }
}
