package com.warrio.app.ui.customer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.warrio.app.data.DigitalWarrantyStatus
import com.warrio.app.ui.claim.WarrantyClaimUiModel
import com.warrio.app.ui.document.DocumentAttachmentUiModel
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ProductDetailsScreen(
    product: WalletProductUiModel?,
    documents: List<DocumentAttachmentUiModel>,
    claims: List<WarrantyClaimUiModel>,
    warrantyStatus: DigitalWarrantyStatus,
    onBack: () -> Unit,
    onAddDocument: () -> Unit,
    onStartClaim: () -> Unit,
) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TextButton(onClick = onBack) {
                Text("Back to wallet")
            }

            if (product == null) {
                MissingProductDetails(onBack = onBack)
            } else {
                ProductDetails(
                    product = product,
                    documents = documents,
                    claims = claims,
                    warrantyStatus = warrantyStatus,
                    onAddDocument = onAddDocument,
                    onStartClaim = onStartClaim,
                )
            }
        }
    }
}

@Composable
private fun ProductDetails(
    product: WalletProductUiModel,
    documents: List<DocumentAttachmentUiModel>,
    claims: List<WarrantyClaimUiModel>,
    warrantyStatus: DigitalWarrantyStatus,
    onAddDocument: () -> Unit,
    onStartClaim: () -> Unit,
) {
    val todayMillis = rememberCurrentDayMillis()
    Text(
        text = product.name,
        style = MaterialTheme.typography.headlineMedium,
    )
    Text(
        text = product.brand,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Product information",
                style = MaterialTheme.typography.titleLarge,
            )
            ProductDetailRow("Model number", product.modelNumber.orNotProvided())
            ProductDetailRow("Serial number", product.serialNumber.orNotProvided())
            ProductDetailRow("Purchase date", product.purchaseDate)
            ProductDetailRow("Warranty period", "${product.warrantyMonths} months")
            warrantyExpiryLabel(product, todayMillis)?.let { Text(it) }
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Warranty claims",
                style = MaterialTheme.typography.titleLarge,
            )
            if (claims.isEmpty()) {
                Text(
                    text = "No claims submitted for this product.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                claims.forEach { claim ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = claim.status.displayName,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Submitted ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(claim.submittedAtEpochMillis))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(claim.description)
                    }
                }
            }
            Button(onClick = onStartClaim) {
                Text("Start a claim")
            }
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Documents",
                style = MaterialTheme.typography.titleLarge,
            )
            if (documents.isEmpty()) {
                Text(
                    text = "No documents attached yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                documents.forEach { document ->
                    Column {
                        Text(
                            text = document.displayName,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = document.readableDescription,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Button(onClick = onAddDocument) {
                Text("Add document")
            }
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Digital warranty",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            when (warrantyStatus) {
                DigitalWarrantyStatus.Checking -> Text("Checking for a digital warranty…")
                DigitalWarrantyStatus.NotIssued -> Text("No retailer-issued warranty on file.")
                DigitalWarrantyStatus.Unavailable -> Text(
                    "Warranty status is unavailable. Reopen product details to try again.",
                )
                is DigitalWarrantyStatus.Verified -> {
                    val warranty = warrantyStatus.warranty
                    val verifiedDate = DateFormat.getDateInstance().format(Date(warranty.verifiedAtEpochMillis))
                    Text("Retailer verified", color = MaterialTheme.colorScheme.primary)
                    ProductDetailRow("Warranty ID", warranty.warrantyId)
                    ProductDetailRow("Verified on", verifiedDate)
                    WarrantyQrButton(warrantyStatus)
                }
            }
        }
    }

    Text(
        text = "Product data is saved on this device and synced to your Warrio account when Firebase is configured.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ProductDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun MissingProductDetails(onBack: () -> Unit) {
    Text(
        text = "Product unavailable",
        style = MaterialTheme.typography.headlineMedium,
    )
    Text(
        text = "The selected product is no longer available in this app session.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(onClick = onBack) {
        Text("Return to wallet")
    }
}

internal fun String.orNotProvided(): String = ifBlank { "Not provided" }
