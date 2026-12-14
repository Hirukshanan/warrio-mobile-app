package com.warrio.app.data

import com.warrio.app.ui.customer.WalletProductUiModel
import com.warrio.app.ui.customer.walletWarrantyLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class DigitalWarrantyTest {
    private val cachedProduct = WalletProductUiModel(
        id = "product-1",
        name = "Sample appliance",
        brand = "Sample brand",
        modelNumber = "TEST-1",
        serialNumber = "old-serial",
        purchaseDate = "2026-12-01",
        warrantyMonths = 12,
    )
    private val serverProduct = cachedProduct.copy(serialNumber = "reviewed-serial", warrantyMonths = 24)

    @Test
    fun completeServerRecordShowsVerifiedWarrantyWithReviewedProduct() {
        val status = digitalWarrantyStatus(true, true, "warranty-1", "retailer-1", 1L, serverProduct)

        assertEquals(DigitalWarrantyStatus.Verified(DigitalWarranty("warranty-1", 1L), serverProduct), status)
        assertEquals(serverProduct, status.productForDisplay(cachedProduct))
        assertEquals("Retailer verified", walletWarrantyLabel(status))
    }

    @Test
    fun missingServerRecordShowsNoWarrantyIssued() {
        val status = digitalWarrantyStatus(true, false, null, null, null, null)

        assertEquals(DigitalWarrantyStatus.NotIssued, status)
    }

    @Test
    fun nonAuthoritativeDataCannotConfirmVerificationOrAbsence() {
        assertEquals(
            DigitalWarrantyStatus.Unavailable,
            digitalWarrantyStatus(false, true, "warranty-1", "retailer-1", 1L, serverProduct),
        )
        assertEquals(
            DigitalWarrantyStatus.Unavailable,
            digitalWarrantyStatus(false, false, null, null, null, null),
        )
        assertEquals("Warranty status unavailable", walletWarrantyLabel(DigitalWarrantyStatus.Unavailable))
        assertEquals(cachedProduct, DigitalWarrantyStatus.Unavailable.productForDisplay(cachedProduct))
    }

    @Test
    fun incompleteServerRecordCannotConfirmVerification() {
        val incompleteRecords = listOf(
            digitalWarrantyStatus(true, true, " ", "retailer-1", 1L, serverProduct),
            digitalWarrantyStatus(true, true, "warranty-1", null, 1L, serverProduct),
            digitalWarrantyStatus(true, true, "warranty-1", "retailer-1", null, serverProduct),
            digitalWarrantyStatus(true, true, "warranty-1", "retailer-1", 0L, serverProduct),
        )

        assertEquals(List(incompleteRecords.size) { DigitalWarrantyStatus.Unavailable }, incompleteRecords)
    }

    @Test
    fun validWarrantyWithoutServerProductCannotMarkCachedDetailsVerified() {
        val status = digitalWarrantyStatus(true, true, "warranty-1", "retailer-1", 1L, null)

        assertEquals(DigitalWarrantyStatus.Unavailable, status)
    }

    @Test
    fun walletSyncReplacesStaleDetailsAndPreservesLocalAdditions() {
        val localOnly = cachedProduct.copy(id = "product-2")
        val cloudOnly = serverProduct.copy(id = "product-3")
        val uploads = newWalletProducts(listOf(cachedProduct, localOnly), setOf(serverProduct.id, cloudOnly.id))

        val merged = mergeWalletProducts(listOf(cachedProduct, localOnly), listOf(serverProduct, cloudOnly))

        assertEquals(listOf(serverProduct, localOnly, cloudOnly), merged)
        assertEquals(listOf(localOnly), uploads)
    }
}
