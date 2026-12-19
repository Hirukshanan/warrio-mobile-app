package com.warrio.app.ui.retailer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.warrio.app.data.WarrantyLookup

@Composable
internal fun RetailerDashboardScreen(
    model: RetailerViewModel,
    onBack: () -> Unit,
    onScanWarranty: () -> Unit,
) {
    val state = model.state
    val focus = LocalFocusManager.current
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding()
                .verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TextButton(onClick = onBack) { Text("Back to dashboard") }
            Text("Retailer dashboard", style = MaterialTheme.typography.headlineMedium)
            OutlinedButton(
                onClick = onScanWarranty,
                enabled = !state.loading,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Scan warranty QR code") }
            when (val result = state.result) {
                null -> {
                    Text("Find an assigned product", style = MaterialTheme.typography.titleLarge)
                    Text("Enter the IDs from your warranty assignment to review the product before issuing coverage.")
                    OutlinedTextField(
                        value = state.customerId,
                        onValueChange = { model.edit(it, state.productId) },
                        label = { Text("Customer ID") },
                        enabled = !state.loading,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = state.productId,
                        onValueChange = { model.edit(state.customerId, it) },
                        label = { Text("Product ID") },
                        enabled = !state.loading,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Button(
                        onClick = {
                            focus.clearFocus()
                            model.lookUp()
                        },
                        enabled = !state.loading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (state.loading) "Checking assignment…" else "Review product")
                    }
                }
                is WarrantyLookup.Review -> {
                    val product = result.product
                    Text("Review coverage", style = MaterialTheme.typography.titleLarge)
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(product.name, style = MaterialTheme.typography.titleLarge)
                            Detail("Brand", product.brand)
                            Detail("Model", product.modelNumber)
                            Detail("Serial number", product.serialNumber)
                            HorizontalDivider()
                            Detail("Purchased", product.purchaseDate)
                            Detail("Coverage", "${product.warrantyMonths} months")
                            HorizontalDivider()
                            Detail("Customer ID", state.customerId)
                            Detail("Product ID", state.productId)
                        }
                    }
                    Text("Confirm these details with the customer. Issuing a warranty locks the product details.")
                    Button(onClick = model::issue, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.loading) "Issuing warranty…" else "Issue warranty")
                    }
                    TextButton(
                        onClick = { model.edit(state.customerId, state.productId) },
                        enabled = !state.loading,
                    ) { Text("Change IDs") }
                }
                is WarrantyLookup.Issued -> {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Warranty issued", style = MaterialTheme.typography.titleLarge)
                            Text("The customer can view this warranty in their product wallet.")
                            SelectionContainer { Text("Warranty ID\n${result.warrantyId}") }
                            Detail("Customer ID", state.customerId)
                            Detail("Product ID", state.productId)
                        }
                    }
                    Button(onClick = { model.edit("", "") }) { Text("Find another product") }
                }
            }
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(0.45f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.ifBlank { "Not provided" }, Modifier.weight(0.55f))
    }
}
