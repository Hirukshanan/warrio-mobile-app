package com.warrio.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WarrantyVerificationTest {
    private val id = "12345678-abcd-4abc-8def-123456789abc"
    private val fields = mapOf<String, Any>(
        "warrantyId" to id, "name" to "Washer", "brand" to "Sample",
        "purchaseDate" to "2024-01-31", "warrantyMonths" to 1,
        "expiryDate" to "2024-02-29", "status" to "EXPIRED",
    )

    @Test
    fun sendsOnlyTheScannedIdAndKeepsTheServerStatus() = runBlocking {
        val result = requestWarrantyVerification(id) { name, parameters ->
            assertEquals("verifyWarranty", name)
            assertEquals(mapOf("warrantyId" to id), parameters)
            fields
        }
        assertEquals(
            WarrantyVerification(id, "Washer", "Sample", "2024-01-31", 1, "2024-02-29", CoverageStatus.EXPIRED),
            result,
        )
        val active = requestWarrantyVerification(id) { _, _ ->
            fields + mapOf("status" to "ACTIVE", "warrantyMonths" to 1.0)
        }
        assertEquals(result.copy(status = CoverageStatus.ACTIVE), active)
    }

    @Test
    fun invalidIdNeverReachesFirebase() {
        for (invalid in listOf("", id.uppercase(), " $id", "warrio:warranty:v1:$id", id.replace("-4", "-3"))) {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { requestWarrantyVerification(invalid) { _, _ -> error("Unexpected call") } }
            }
        }
    }

    @Test
    fun rejectsMissingFieldsAndInconsistentResponses() {
        val invalid = listOf(
            "warrantyId" to id.replaceFirst("1", "2"), "status" to "UNKNOWN",
            "name" to " ", "brand" to 42, "purchaseDate" to "2024-02-31",
            "expiryDate" to "2024-03-01", "warrantyMonths" to 1.5,
            "warrantyMonths" to "1", "warrantyMonths" to 0, "warrantyMonths" to 121,
        )
        for (response in fields.keys.map { fields - it } + invalid.map { fields + it }) {
            assertThrows(IllegalStateException::class.java) {
                runBlocking { requestWarrantyVerification(id) { _, _ -> response } }
            }
        }
    }
}
