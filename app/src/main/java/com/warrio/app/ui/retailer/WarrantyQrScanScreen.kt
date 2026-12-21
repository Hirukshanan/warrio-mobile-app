package com.warrio.app.ui.retailer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class WarrantyQrScanState(
    private val scope: CoroutineScope,
    private val scan: suspend () -> WarrantyQrScanResult,
) {
    var scanning by mutableStateOf(false)
        private set
    var result by mutableStateOf<WarrantyQrScanResult?>(null)
        private set

    fun start() {
        if (scanning) return
        scanning = true
        result = null
        scope.launch {
            try {
                result = scan()
            } finally {
                scanning = false
            }
        }
    }
}

@Composable
internal fun WarrantyQrScanScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember(context, scope) { WarrantyQrScanState(scope) { scanWarrantyQr(context) } }
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TextButton(onClick = onBack) { Text("Back to retailer dashboard") }
            Text("Scan warranty QR code", style = MaterialTheme.typography.headlineMedium)
            Text("Ask the customer to open the warranty QR code in their product wallet.")
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                when (val result = state.result) {
                    null -> if (state.scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                    WarrantyQrScanResult.Cancelled -> Text("Scan cancelled.")
                    WarrantyQrScanResult.Invalid -> Text(
                        "This isn't a Warrio warranty QR code. Check the code and try again.",
                        color = MaterialTheme.colorScheme.error,
                    )
                    WarrantyQrScanResult.Failed -> Text(
                        "Scan didn't finish. Try again. If this keeps happening, check your connection and Google Play services.",
                        color = MaterialTheme.colorScheme.error,
                    )
                    is WarrantyQrScanResult.Scanned -> Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Warranty ID", style = MaterialTheme.typography.titleMedium)
                            Text(result.warrantyId)
                            Text("This scan only reads the ID. Warranty coverage has not been verified.")
                        }
                    }
                }
            }
            Button(onClick = state::start, enabled = !state.scanning, modifier = Modifier.fillMaxWidth()) {
                Text(
                    when {
                        state.scanning -> "Scanning…"
                        state.result is WarrantyQrScanResult.Scanned -> "Scan another code"
                        state.result == null -> "Open scanner"
                        else -> "Try again"
                    },
                )
            }
        }
    }
}
