package com.warrio.app.ui.retailer

import com.warrio.app.data.RetailerRepository
import com.warrio.app.data.WarrantyLookup
import com.warrio.app.data.WarrantyTarget
import com.warrio.app.data.parseWarrantyLookup
import com.warrio.app.ui.RetailerAccess
import com.warrio.app.ui.retailerAccessStates
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RetailerViewModelTest {
    private val fields = mapOf(
        "version" to "123:456", "name" to "Washer", "brand" to "Sample",
        "purchaseDate" to "2026-01-01", "warrantyMonths" to 24, "serialNumber" to "ABC",
    )
    private val target = WarrantyTarget("customer", "product")
    private val preview = parseWarrantyLookup(target.productId, fields) as WarrantyLookup.Review
    private val repository = FakeRetailer()
    private val model = RetailerViewModel(repository)

    @Test
    fun onlyConfirmedRetailersGetDashboardAccess() = runBlocking {
        val networks = flowOf(true, false, true)
        assertEquals(listOf(RetailerAccess.Active), retailerAccessStates(repository, networks).toList())
        repository.accessCheck = { false }
        assertEquals(listOf(RetailerAccess.Hidden), retailerAccessStates(repository, networks).toList())
        assertEquals(listOf(RetailerAccess.Hidden), retailerAccessStates(null, networks).toList())
    }

    @Test
    fun missingAccessFunctionKeepsRetailerControlsHidden() = runBlocking {
        repository.accessCheck = { error("getRetailerAccess is not deployed") }
        val states = retailerAccessStates(repository, flowOf(true, true, false, true)).toList()
        assertEquals(listOf(RetailerAccess.Hidden, RetailerAccess.Hidden), states)
    }

    @Test
    fun reconnectRetriesFailedAccessInTheSameSession() = runBlocking {
        var attempts = 0
        repository.accessCheck = {
            if (++attempts == 1) throw IOException("Offline")
            true
        }
        val networks = flowOf(false, false, true, true, false, true)
        val states = retailerAccessStates(repository, networks).toList()
        assertEquals(listOf(RetailerAccess.Hidden, RetailerAccess.Active), states)
        assertEquals(2, attempts)
    }

    @Test(timeout = 5000)
    fun endingSessionCancelsPendingRetryBeforeAnotherAccountConnects() = runBlocking {
        val networks = MutableSharedFlow<Boolean>(replay = 1)
        networks.emit(false)
        val failed = CompletableDeferred<Unit>()
        val oldStates = mutableListOf<RetailerAccess>()
        repository.accessCheck = { throw IOException("Offline") }
        val oldSession = launch {
            retailerAccessStates(repository, networks).collect {
                oldStates.add(it)
                failed.complete(Unit)
            }
        }
        failed.await()
        oldSession.cancelAndJoin()
        assertEquals(0, networks.subscriptionCount.value)
        repository.accessCheck = { true }
        networks.emit(true)
        val customer = FakeRetailer().apply { accessCheck = { false } }
        assertEquals(listOf(RetailerAccess.Hidden), retailerAccessStates(customer, networks).toList())
        assertEquals(listOf(RetailerAccess.Hidden), oldStates)
    }

    @Test
    fun cancelledAccessCheckPropagatesCancellation() {
        repository.accessCheck = { throw CancellationException() }
        assertThrows(CancellationException::class.java) {
            runBlocking { retailerAccessStates(repository, flowOf(true)).toList() }
        }
    }

    @Test
    fun incompleteOrInvalidDetailsCannotBeConfirmed() {
        for (invalid in listOf(fields - "version", fields + ("warrantyMonths" to 0),
            fields + ("purchaseDate" to "2026-02-30"), mapOf("warrantyId" to " "))) {
            assertThrows(RuntimeException::class.java) { parseWarrantyLookup("product", invalid) }
        }
    }

    @Test
    fun invalidIdsAndUnreviewedIssueDoNotCallServer() = runBlocking {
        for (id in listOf(" ", "customer/other", "..", "__hidden__", "x".repeat(1501))) {
            model.edit(id, target.productId)
            model.request(issue = false)
            assertNotNull(model.state.error)
        }
        model.edit(target.customerId, target.productId)
        model.request(issue = true)
        assertTrue(repository.lookups.isEmpty())
        assertTrue(repository.issues.isEmpty())
    }

    @Test
    fun reviewAndConfirmOnceWithExactVersion() = runBlocking {
        model.edit(" customer ", " product ")
        model.request(issue = false)
        assertEquals(listOf(target), repository.lookups)
        assertEquals(preview, model.state.result)
        assertEquals("ABC", preview.product.serialNumber)
        assertTrue(repository.issues.isEmpty())
        model.request(issue = true)
        model.request(issue = true)
        assertEquals(listOf(target to "123:456"), repository.issues)
        assertEquals(WarrantyLookup.Issued("issued"), model.state.result)
        model.edit("", "")
        assertEquals(RetailerState(), model.state)
    }

    @Test
    fun editsDiscardApprovalAndExistingWarrantyCannotBeReissued() = runBlocking {
        model.edit(target.customerId, target.productId)
        model.request(issue = false)
        model.edit(target.customerId, "another")
        model.request(issue = true)
        assertNull(model.state.result)
        repository.result = parseWarrantyLookup("another", mapOf("warrantyId" to "existing"))
        model.request(issue = false)
        model.request(issue = true)
        assertEquals(WarrantyLookup.Issued("existing"), model.state.result)
        assertTrue(repository.issues.isEmpty())
    }

    @Test
    fun failedIssueRequiresFreshLookupAndKeepsIds() = runBlocking {
        model.edit(target.customerId, target.productId)
        model.request(issue = false)
        repository.fail = true
        model.request(issue = true)
        model.request(issue = true)
        assertEquals(1, repository.issues.size)
        assertNull(model.state.result)
        assertNotNull(model.state.error)
        assertEquals(target.productId, model.state.productId)
        repository.fail = false
        model.request(issue = false)
        assertEquals(preview, model.state.result)
        assertNull(model.state.error)
    }

    @Test
    fun inFlightRequestBlocksEditsAndDoubleTap() = runBlocking {
        model.edit(target.customerId, target.productId)
        model.request(issue = false)
        val pending = CompletableDeferred<Unit>()
        repository.pending = pending
        val first = launch { model.request(issue = true) }
        repository.started.await()
        assertTrue(model.state.loading)
        model.edit("other", "different")
        model.request(issue = true)
        pending.complete(Unit)
        first.join()
        assertEquals(target.customerId, model.state.customerId)
        assertEquals(1, repository.issues.size)
    }

    private inner class FakeRetailer : RetailerRepository {
        val lookups = mutableListOf<WarrantyTarget>()
        val issues = mutableListOf<Pair<WarrantyTarget, String>>()
        var result: WarrantyLookup = preview
        var fail = false
        val started = CompletableDeferred<Unit>()
        var pending: CompletableDeferred<Unit>? = null

        var accessCheck: suspend () -> Boolean = { true }

        override suspend fun hasAccess() = accessCheck()

        override suspend fun verifyWarranty(warrantyId: String): Nothing = error("Unexpected verification")

        override suspend fun review(target: WarrantyTarget): WarrantyLookup {
            lookups.add(target)
            return result
        }

        override suspend fun issue(target: WarrantyTarget, version: String): String {
            issues.add(target to version)
            started.complete(Unit)
            pending?.await()
            check(!fail)
            return "issued"
        }
    }
}
