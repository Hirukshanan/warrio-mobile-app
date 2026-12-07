package com.warrio.app.ui

import com.warrio.app.auth.AuthResult
import com.warrio.app.auth.FakeAuthRepository
import com.warrio.app.auth.stableFakeUserId
import com.warrio.app.ui.claim.WarrantyClaimUiModel
import com.warrio.app.ui.customer.WalletProductUiModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyAccountMigrationTest {
    @Test
    fun legacyIdMatchesPreviouslyUsedFakeSignInId() = runBlocking {
        val previousSignIn = FakeAuthRepository().signIn(" Customer@Example.com ", "password123")

        assertTrue(previousSignIn is AuthResult.Success)
        assertEquals(
            (previousSignIn as AuthResult.Success).session.userId,
            stableFakeUserId("customer@example.com"),
        )
    }

    @Test
    fun importKeepsLegacyProductsAndPrefersFirebaseCopyOnDuplicateId() {
        val oldProduct = product(id = "old-product", name = "Old product")
        val olderDuplicate = product(id = "same-product", name = "Legacy copy")
        val currentDuplicate = product(id = "same-product", name = "Firebase copy")

        val migrated = mergeAccountRecords(
            destinationRecords = listOf(currentDuplicate),
            importedRecords = listOf(oldProduct, olderDuplicate),
        ) { it.id }

        assertEquals(listOf(currentDuplicate, oldProduct), migrated)
    }

    @Test
    fun importKeepsLegacyClaimsAndPrefersFirebaseCopyOnDuplicateId() {
        val oldClaim = claim(id = "old-claim", description = "Legacy description")
        val olderDuplicate = claim(id = "same-claim", description = "Legacy copy")
        val currentDuplicate = claim(id = "same-claim", description = "Firebase copy")

        val migrated = mergeAccountRecords(
            destinationRecords = listOf(currentDuplicate),
            importedRecords = listOf(oldClaim, olderDuplicate),
        ) { it.id }

        assertEquals(listOf(currentDuplicate, oldClaim), migrated)
    }

    private fun product(id: String, name: String) = WalletProductUiModel(
        id = id,
        name = name,
        brand = "Brand",
        modelNumber = "Model",
        serialNumber = "Serial",
        purchaseDate = "2025-01-01",
        warrantyMonths = 12,
    )

    private fun claim(id: String, description: String) = WarrantyClaimUiModel(
        id = id,
        productId = "old-product",
        description = description,
    )
}
