package com.warrio.app.ui.customer

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.warrio.app.data.DigitalWarranty
import com.warrio.app.data.DigitalWarrantyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WarrantyQrTest {
    private val id = "ad20e084-30dd-41fd-82ab-e83eee21a300"
    private fun verified(value: String) = DigitalWarrantyStatus.Verified(
        DigitalWarranty(value, 1L),
        WalletProductUiModel("product", "Washer", "Brand", "ABC", "serial", "2026-01-01", 24),
    )

    @Test
    fun onlyVerifiedWarrantiesCanGenerateCodes() {
        assertNull(warrantyQrPayload(DigitalWarrantyStatus.Checking))
        assertNull(warrantyQrPayload(DigitalWarrantyStatus.Unavailable))
        assertNull(warrantyQrPayload(DigitalWarrantyStatus.NotIssued))
    }

    @Test
    fun malformedReferencesAreNeverEncoded() {
        for (value in listOf("", "customer@example.test", " $id", "$id/extra", "$id\n")) {
            assertNull(warrantyQrPayload(verified(value)))
        }
    }

    @Test
    fun decodedQrContainsOnlyTheVersionedWarrantyReference() {
        val matrix = encodeWarrantyQr(requireNotNull(warrantyQrPayload(verified(id))))
        val scale = 8
        val width = matrix.width * scale
        val pixels = IntArray(width * width) { i ->
            if (matrix[i % width / scale, i / width / scale]) 0x000000 else 0xffffff
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, width, pixels)))
        assertEquals("warrio:warranty:v1:$id", QRCodeReader().decode(bitmap).text)
    }
}
