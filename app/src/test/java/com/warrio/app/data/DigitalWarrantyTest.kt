package com.warrio.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DigitalWarrantyTest {
    @Test
    fun completeServerRecordShowsVerifiedWarranty() {
        val status = digitalWarrantyStatus(true, true, "warranty-1", "retailer-1", 1L)

        assertEquals(DigitalWarrantyStatus.Verified(DigitalWarranty("warranty-1", 1L)), status)
    }

    @Test
    fun missingServerRecordShowsNoWarrantyIssued() {
        val status = digitalWarrantyStatus(true, false, null, null, null)

        assertEquals(DigitalWarrantyStatus.NotIssued, status)
    }

    @Test
    fun nonAuthoritativeDataCannotConfirmVerificationOrAbsence() {
        assertEquals(
            DigitalWarrantyStatus.Unavailable,
            digitalWarrantyStatus(false, true, "warranty-1", "retailer-1", 1L),
        )
        assertEquals(
            DigitalWarrantyStatus.Unavailable,
            digitalWarrantyStatus(false, false, null, null, null),
        )
    }

    @Test
    fun incompleteServerRecordCannotConfirmVerification() {
        val incompleteRecords = listOf(
            digitalWarrantyStatus(true, true, " ", "retailer-1", 1L),
            digitalWarrantyStatus(true, true, "warranty-1", null, 1L),
            digitalWarrantyStatus(true, true, "warranty-1", "retailer-1", null),
            digitalWarrantyStatus(true, true, "warranty-1", "retailer-1", 0L),
        )

        assertEquals(List(incompleteRecords.size) { DigitalWarrantyStatus.Unavailable }, incompleteRecords)
    }
}
