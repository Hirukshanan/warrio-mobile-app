package com.warrio.app.ui.retailer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.warrio.app.data.CoverageStatus
import com.warrio.app.data.WarrantyVerification

@Composable
internal fun WarrantyVerificationResult(state: VerificationState) {
    when (state) {
        VerificationState.Idle -> Unit
        is VerificationState.Loading -> {
            Text("Checking warranty coverage…")
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
        }
        is VerificationState.Success -> CoverageCard(state.warranty)
        is VerificationState.Failure -> Text(state.reason.message(), color = MaterialTheme.colorScheme.error)
    }
}

internal fun VerificationError.message(): String = when (this) {
    VerificationError.SIGN_IN_REQUIRED -> "Sign in again with your retailer account to verify warranties."
    VerificationError.ACCESS_DENIED -> "Retailer access is required. Ask your administrator to check your access."
    VerificationError.UNAVAILABLE -> "Warranty unavailable. Check the QR code and your retailer assignment."
    VerificationError.INVALID_ID -> "Invalid warranty ID. Scan the QR code from the customer’s product wallet."
    VerificationError.REVIEW_REQUIRED -> "Warranty details need review. Contact your administrator."
    VerificationError.RETRY -> "Couldn’t verify coverage. Check your connection and retry, or try again later."
}

@Composable
private fun CoverageCard(warranty: WarrantyVerification) {
    val active = warranty.status == CoverageStatus.ACTIVE
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (active) colors.primaryContainer else colors.surfaceVariant),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (active) "Active warranty" else "Expired warranty", style = MaterialTheme.typography.titleLarge)
            Text(if (active) "Covered through ${warranty.expiryDate}" else "Coverage ended ${warranty.expiryDate}")
            HorizontalDivider()
            Text(warranty.name, style = MaterialTheme.typography.titleMedium)
            Text(warranty.brand)
            Text("Purchased ${warranty.purchaseDate}")
            Text(if (warranty.warrantyMonths == 1) "1 month of coverage" else "${warranty.warrantyMonths} months of coverage")
            HorizontalDivider()
            Text("Warranty ID", style = MaterialTheme.typography.labelLarge)
            Text(warranty.warrantyId, style = MaterialTheme.typography.bodySmall)
        }
    }
}
