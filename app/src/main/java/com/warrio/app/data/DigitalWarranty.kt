package com.warrio.app.data

import com.warrio.app.ui.customer.WalletProductUiModel

internal data class DigitalWarranty(
    val warrantyId: String,
    val verifiedAtEpochMillis: Long,
)

internal sealed interface DigitalWarrantyStatus {
    data object Checking : DigitalWarrantyStatus
    data object NotIssued : DigitalWarrantyStatus
    data object Unavailable : DigitalWarrantyStatus
    data class Verified(
        val warranty: DigitalWarranty,
        val product: WalletProductUiModel,
    ) : DigitalWarrantyStatus
}

internal fun DigitalWarrantyStatus.productForDisplay(cachedProduct: WalletProductUiModel?) =
    (this as? DigitalWarrantyStatus.Verified)?.product ?: cachedProduct

internal fun digitalWarrantyStatus(
    hasAuthoritativeData: Boolean,
    exists: Boolean,
    warrantyId: String?,
    retailerId: String?,
    verifiedAtEpochMillis: Long?,
    serverProduct: WalletProductUiModel?,
): DigitalWarrantyStatus = when {
    !hasAuthoritativeData -> DigitalWarrantyStatus.Unavailable
    !exists -> DigitalWarrantyStatus.NotIssued
    warrantyId.isNullOrBlank() || retailerId.isNullOrBlank() ||
        verifiedAtEpochMillis == null || verifiedAtEpochMillis <= 0L ||
        serverProduct == null -> DigitalWarrantyStatus.Unavailable
    else -> DigitalWarrantyStatus.Verified(DigitalWarranty(warrantyId, verifiedAtEpochMillis), serverProduct)
}
