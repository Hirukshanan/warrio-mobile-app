package com.warrio.app.ui.retailer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal class WarrantyQrScanState(
    private val scope: CoroutineScope,
    private val verification: WarrantyVerificationViewModel,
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
        verification.reset()
        scope.launch {
            try {
                val scanned = scan()
                ensureActive()
                result = scanned
                if (scanned is WarrantyQrScanResult.Scanned) verification.verify(scanned.warrantyId)
            } finally {
                scanning = false
            }
        }
    }
}

@Composable
internal fun WarrantyQrScanScreen(model: WarrantyVerificationViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember(context, scope, model) {
        WarrantyQrScanState(scope, model) { scanWarrantyQr(context) }
    }
    val verification = model.state
    val retry = verification is VerificationState.Failure && verification.reason == VerificationError.RETRY
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TextButton(onClick = onBack) { Text("Back to retailer dashboard") }
            Text("Scan warranty QR code", style = MaterialTheme.typography.headlineMedium)
            if (verification == VerificationState.Idle) {
                Text("Ask the customer to open the warranty QR code in their product wallet.")
            }
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                when (state.result) {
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
                    is WarrantyQrScanResult.Scanned -> if (verification == VerificationState.Idle) {
                        Text("Verification was interrupted. Scan the code again.")
                    }
                }
                WarrantyVerificationResult(verification)
            }
            if (retry) {
                Button(onClick = model::retry, modifier = Modifier.fillMaxWidth()) { Text("Retry verification") }
                OutlinedButton(onClick = state::start, modifier = Modifier.fillMaxWidth()) { Text("Scan another code") }
            } else {
                Button(onClick = state::start, enabled = !state.scanning, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        when {
                            state.scanning -> "Scanning…"
                            verification != VerificationState.Idle -> "Scan another code"
                            state.result == null -> "Open scanner"
                            else -> "Try again"
                        },
                    )
                }
            }
        }
    }
}
