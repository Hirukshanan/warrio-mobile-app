package com.warrio.app.ui

import com.warrio.app.data.AccountCloudSnapshot
import com.warrio.app.ui.claim.WarrantyClaimUiModel
import com.warrio.app.ui.customer.WalletProductUiModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountSyncResultTest {
    private val product = WalletProductUiModel(
        id = "product-1",
        name = "Sample appliance",
        brand = "Sample brand",
        modelNumber = "MODEL-1",
        serialNumber = "SERIAL-1",
        purchaseDate = "2026-12-01",
        warrantyMonths = 12,
    )
    private val claim = WarrantyClaimUiModel(
        id = "claim-1",
        productId = product.id,
        description = "The appliance stopped working.",
    )

    @Test
    fun syncCompletingAfterSignOutCannotRestoreWalletClaimsOrReminders() = runBlocking {
        val wallet = mutableListOf(product)
        val claims = mutableMapOf(product.id to listOf(claim))
        val scheduledReminders = mutableSetOf(product.id)
        val syncResult = CompletableDeferred<AccountCloudSnapshot>()
        var activeAccountId: String? = "account-1"
        var authenticatedAccountId: String? = "account-1"
        var loadRequest = 1
        var persisted = false
        var applied = false

        val sync = launch(start = CoroutineStart.UNDISPATCHED) {
            val snapshot = syncResult.await()
            applied = applyAccountSyncResultIfCurrent(
                accountId = "account-1",
                loadRequest = 1,
                activeAccountId = activeAccountId,
                activeLoadRequest = loadRequest,
                authenticatedAccountId = authenticatedAccountId,
                snapshot = snapshot,
                walletProducts = wallet,
                productClaims = claims,
                persist = { _, _ -> persisted = true },
                scheduleReminder = { scheduledReminders.add(it.id) },
            )
        }

        // Sign out while the cloud request is still pending.
        loadRequest += 1
        scheduledReminders.remove(product.id)
        authenticatedAccountId = null
        activeAccountId = null
        wallet.clear()
        claims.clear()

        syncResult.complete(AccountCloudSnapshot(listOf(product), listOf(claim)))
        sync.join()

        assertFalse(applied)
        assertTrue(wallet.isEmpty())
        assertTrue(claims.isEmpty())
        assertTrue(scheduledReminders.isEmpty())
        assertFalse(persisted)
    }

    @Test
    fun earlierSyncCannotApplyAfterSameAccountSignsInAgain() {
        val wallet = mutableListOf<WalletProductUiModel>()
        val claims = mutableMapOf<String, List<WarrantyClaimUiModel>>()
        val applied = applyAccountSyncResultIfCurrent(
            accountId = "account-1",
            loadRequest = 1,
            activeAccountId = "account-1",
            activeLoadRequest = 2,
            authenticatedAccountId = "account-1",
            snapshot = AccountCloudSnapshot(listOf(product), listOf(claim)),
            walletProducts = wallet,
            productClaims = claims,
            persist = { _, _ -> error("Stale sync must not persist") },
            scheduleReminder = { error("Stale sync must not schedule reminders") },
        )

        assertFalse(applied)
        assertTrue(wallet.isEmpty())
        assertTrue(claims.isEmpty())
    }

    @Test
    fun currentAccountSyncUsesServerDetailsForMatchingProductId() {
        val serverProduct = product.copy(serialNumber = "REVIEWED-SERIAL", warrantyMonths = 24)
        val wallet = mutableListOf(product)
        val claims = mutableMapOf<String, List<WarrantyClaimUiModel>>()
        val reminders = mutableListOf<WalletProductUiModel>()
        var persisted = false
        val applied = applyAccountSyncResultIfCurrent(
            accountId = "account-1",
            loadRequest = 1,
            activeAccountId = "account-1",
            activeLoadRequest = 1,
            authenticatedAccountId = "account-1",
            snapshot = AccountCloudSnapshot(listOf(serverProduct), listOf(claim)),
            walletProducts = wallet,
            productClaims = claims,
            persist = { products, savedClaims ->
                persisted = products == listOf(serverProduct) && savedClaims == listOf(claim)
            },
            scheduleReminder = { reminders.add(it) },
        )

        assertTrue(applied)
        assertTrue(persisted)
        assertTrue(wallet == listOf(serverProduct))
        assertTrue(claims[product.id] == listOf(claim))
        assertTrue(reminders == listOf(serverProduct))
    }
}
