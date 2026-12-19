package com.warrio.app.ui.retailer

import com.google.mlkit.common.MlKitException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WarrantyQrScannerTest {
    private val id = "12345678-abcd-4abc-8def-123456789abc"
    private val payload = "warrio:warranty:v1:$id"

    @Test
    fun acceptsIssuedFormatAndReturnsOnlyTheId() = runBlocking {
        for (variant in "89ab") {
            val issuedId = id.replace("-8def", "-${variant}def")
            assertEquals(
                WarrantyQrScanResult.Scanned(issuedId),
                readWarrantyQr { "warrio:warranty:v1:$issuedId" },
            )
        }
    }

    @Test
    fun rejectsMissingUnrelatedAndModifiedPayloads() = runBlocking {
        for (raw in listOf(
            null, "", " ", id, "https://example.org/$payload",
            payload.replace("v1", "v2"), payload.replace("warranty", "product"),
            " $payload", "$payload\n", "$payload?extra=1", "$payload:extra",
        )) {
            assertEquals(WarrantyQrScanResult.Invalid, readWarrantyQr { raw })
        }
    }

    @Test
    fun rejectsNonCanonicalIdsAndWrongUuidVersionOrVariant() = runBlocking {
        for (invalidId in listOf(
            "", id.uppercase(), id.dropLast(1), id.replace("-", ""), id.replace('a', 'g'),
            id.replace("-4abc", "-5abc"), id.replace("-8def", "-cdef"),
        )) {
            assertEquals(WarrantyQrScanResult.Invalid, readWarrantyQr { "warrio:warranty:v1:$invalidId" })
        }
    }

    @Test
    fun distinguishesScannerDismissalFromFailure() = runBlocking {
        assertEquals(WarrantyQrScanResult.Cancelled, readWarrantyQr { throw CancellationException() })
        assertEquals(WarrantyQrScanResult.Failed, readWarrantyQr { error("Scanner unavailable") })
    }

    @Test
    fun handlesScannerDismissalReportedAsAnMlKitError() {
        assertEquals(WarrantyQrScanResult.Cancelled, scannerErrorResult(MlKitException.CODE_SCANNER_CANCELLED))
        assertEquals(WarrantyQrScanResult.Failed, scannerErrorResult(MlKitException.UNAVAILABLE))
    }

    @Test
    fun callerCancellationDoesNotDeliverAScanResult() = runBlocking {
        var result: WarrantyQrScanResult? = null
        launch {
            result = readWarrantyQr {
                cancel()
                throw CancellationException()
            }
        }.join()
        assertNull(result)
    }
}
