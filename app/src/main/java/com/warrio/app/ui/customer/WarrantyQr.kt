package com.warrio.app.ui.customer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.warrio.app.data.DigitalWarrantyStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Only encode the opaque UUID format produced by issueWarranty.
private val issuedId = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

internal fun warrantyQrPayload(status: DigitalWarrantyStatus): String? {
    if (status !is DigitalWarrantyStatus.Verified) return null
    val id = status.warranty.warrantyId
    return if (issuedId.matches(id)) "warrio:warranty:v1:$id" else null
}

internal fun encodeWarrantyQr(payload: String): BitMatrix = QRCodeWriter().encode(
    payload, BarcodeFormat.QR_CODE, 0, 0,
    mapOf(EncodeHintType.MARGIN to 4, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M),
)

@Composable
internal fun WarrantyQrButton(status: DigitalWarrantyStatus.Verified) {
    val payload = warrantyQrPayload(status)
    if (payload == null) {
        Text("QR code unavailable for this warranty ID.")
        return
    }
    key(payload) {
        var showCode by remember { mutableStateOf(false) }
        Button(onClick = { showCode = true }) { Text("Show QR code") }
        if (showCode) {
            AlertDialog(
                onDismissRequest = { showCode = false },
                title = { Text("Warranty QR code") },
                text = {
                    androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())) {
                        WarrantyCode(payload)
                        Text("This code contains your warranty ID. Share it only with an authorized service provider.")
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showCode = false }) { Text("Close") }
                },
            )
        }
    }
}

@Composable
private fun WarrantyCode(payload: String) {
    val result by produceState<Result<BitMatrix>?>(null, payload) {
        value = withContext(Dispatchers.Default) {
            try {
                Result.success(encodeWarrantyQr(payload))
            } catch (error: WriterException) {
                Result.failure(error)
            } catch (error: IllegalArgumentException) {
                Result.failure(error)
            }
        }
    }
    val matrix = result?.getOrNull()
    if (matrix == null) {
        Text(if (result == null) "Generating QR code…" else "Could not generate the code. Close and try again.")
        return
    }
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(1f).semantics {
            contentDescription = "QR code for the retailer-issued warranty"
        },
    ) {
        // Whole pixels keep module edges sharp. The white quiet zone is part of the matrix.
        drawRect(Color.White)
        val unit = (size.minDimension / matrix.width).toInt()
        val inset = ((size.minDimension - unit * matrix.width) / 2).toInt()
        val block = Size(unit.toFloat(), unit.toFloat())
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) {
                    drawRect(Color.Black, Offset((inset + x * unit).toFloat(), (inset + y * unit).toFloat()), block)
                }
            }
        }
    }
}
