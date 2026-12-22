package com.warrio.app.ui.retailer

import android.content.Context
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.warrio.app.data.awaitResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal sealed interface WarrantyQrScanResult {
    // The ID still requires an authorized server lookup before it can be trusted.
    data class Scanned(val warrantyId: String) : WarrantyQrScanResult
    data object Invalid : WarrantyQrScanResult
    data object Cancelled : WarrantyQrScanResult
    data object Failed : WarrantyQrScanResult
}

private val warrantyPayload = Regex(
    "warrio:warranty:v1:([0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12})",
)

internal suspend fun scanWarrantyQr(context: Context): WarrantyQrScanResult = readWarrantyQr {
    val options = GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
        .build()
    val barcode = GmsBarcodeScanning.getClient(context, options).startScan().awaitResult()
    barcode.takeIf { it.format == Barcode.FORMAT_QR_CODE }?.rawValue
}

internal suspend fun readWarrantyQr(scan: suspend () -> String?): WarrantyQrScanResult {
    val raw = try {
        scan()
    } catch (_: CancellationException) {
        // Closing the scanner cancels its Task. Leaving the screen cancels the caller.
        currentCoroutineContext().ensureActive()
        return WarrantyQrScanResult.Cancelled
    } catch (error: Exception) {
        currentCoroutineContext().ensureActive()
        return scannerErrorResult((error as? MlKitException)?.errorCode)
    }
    val match = raw?.let(warrantyPayload::matchEntire) ?: return WarrantyQrScanResult.Invalid
    return WarrantyQrScanResult.Scanned(match.groupValues[1])
}

internal fun scannerErrorResult(code: Int?): WarrantyQrScanResult =
    if (code == MlKitException.CODE_SCANNER_CANCELLED) WarrantyQrScanResult.Cancelled
    else WarrantyQrScanResult.Failed
