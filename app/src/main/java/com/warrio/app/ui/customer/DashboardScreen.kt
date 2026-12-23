package com.warrio.app.ui.customer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@Composable
fun DashboardScreen(
    products: List<WalletProductUiModel>,
    notificationsAllowed: Boolean,
    onEnableNotifications: () -> Unit,
    onOpenWallet: () -> Unit,
    onSignOut: () -> Unit,
    onOpenRetailer: (() -> Unit)? = null,
) {
    val todayMillis = rememberCurrentDayMillis()
    val upcomingExpiries = upcomingWarrantyExpiries(products, todayMillis)
    CustomerScaffold(
        selectedTab = CustomerTab.DASHBOARD,
        onSelectTab = { selectedTab ->
            if (selectedTab == CustomerTab.WALLET) onOpenWallet()
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            TextButton(
                onClick = onSignOut,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text("Sign out")
            }
            Text(
                text = "Customer dashboard",
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                text = "Keep your products, warranties, and claims in one place.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (onOpenRetailer != null) {
                Button(onClick = onOpenRetailer, modifier = Modifier.fillMaxWidth()) {
                    Text("Retailer dashboard")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DashboardSummaryCard(
                    value = products.size.toString(),
                    label = "Products",
                    modifier = Modifier.weight(1f),
                )
                DashboardSummaryCard(
                    value = upcomingExpiries.size.toString(),
                    label = "Expiring within 30 days",
                    modifier = Modifier.weight(1f),
                )
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Warranty reminders", style = MaterialTheme.typography.titleLarge)
                    if (upcomingExpiries.isEmpty()) {
                        Text(
                            "No warranties expire in the next 30 days.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        upcomingExpiries.forEach { (product, daysLeft) ->
                            Text(
                                text = "${product.name} — ${warrantyReminderLabel(daysLeft)}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    if (products.isNotEmpty() && !notificationsAllowed) {
                        Button(onClick = onEnableNotifications) {
                            Text("Enable warranty notifications")
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Your product wallet is ready",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Registered and scanned products will appear in your wallet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onOpenWallet) {
                        Text("Open wallet")
                    }
                }
            }
        }
    }
}

internal fun upcomingWarrantyExpiries(
    products: List<WalletProductUiModel>,
    todayMillis: Long,
): List<Pair<WalletProductUiModel, Long>> = products.mapNotNull { product ->
    if (product.warrantyMonths <= 0) return@mapNotNull null
    val daysLeft = warrantyDaysUntilExpiry(product.purchaseDate, product.warrantyMonths, todayMillis)
    if (daysLeft != null && daysLeft in 0L..30L) product to daysLeft else null
}.sortedBy { it.second }

internal fun warrantyReminderLabel(daysLeft: Long): String = when (daysLeft) {
    0L -> "expires today"
    1L -> "expires in 1 day"
    else -> "expires in $daysLeft days"
}

internal fun warrantyExpiryLabel(
    product: WalletProductUiModel,
    todayMillis: Long = System.currentTimeMillis(),
): String? {
    if (product.warrantyMonths <= 0) return null
    val daysLeft = warrantyDaysUntilExpiry(product.purchaseDate, product.warrantyMonths, todayMillis)
        ?: return null
    return when {
        daysLeft < 0 -> "Warranty expired"
        daysLeft == 0L -> "Warranty expires today"
        else -> null
    }
}

internal fun warrantyDaysUntilExpiry(
    purchaseDate: String,
    warrantyMonths: Int,
    todayMillis: Long = System.currentTimeMillis(),
): Long? = runCatching {
    val purchase = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
        isLenient = false
    }.parse(purchaseDate) ?: return@runCatching null
    val expiry = Calendar.getInstance().apply {
        time = purchase
        add(Calendar.MONTH, warrantyMonths)
    }
    val today = Calendar.getInstance().apply { timeInMillis = todayMillis }
    calendarDayOrdinal(expiry) - calendarDayOrdinal(today)
}.getOrNull()

private fun calendarDayOrdinal(calendar: Calendar): Long {
    val utcDay = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT).apply {
        clear()
        set(calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH))
    }
    return utcDay.timeInMillis / MILLIS_PER_DAY
}

private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L

@Composable
private fun DashboardSummaryCard(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
