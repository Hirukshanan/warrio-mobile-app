package com.warrio.app.data

internal data class DigitalWarranty(
    val warrantyId: String,
    val verifiedAtEpochMillis: Long,
)

internal sealed interface DigitalWarrantyStatus {
    data object Checking : DigitalWarrantyStatus
    data object NotIssued : DigitalWarrantyStatus
    data object Unavailable : DigitalWarrantyStatus
    data class Verified(val warranty: DigitalWarranty) : DigitalWarrantyStatus
}

internal fun digitalWarrantyStatus(
    hasAuthoritativeData: Boolean,
    exists: Boolean,
    warrantyId: String?,
    retailerId: String?,
    verifiedAtEpochMillis: Long?,
): DigitalWarrantyStatus = when {
    !hasAuthoritativeData -> DigitalWarrantyStatus.Unavailable
    !exists -> DigitalWarrantyStatus.NotIssued
    warrantyId.isNullOrBlank() || retailerId.isNullOrBlank() ||
        verifiedAtEpochMillis == null || verifiedAtEpochMillis <= 0L -> DigitalWarrantyStatus.Unavailable
    else -> DigitalWarrantyStatus.Verified(DigitalWarranty(warrantyId, verifiedAtEpochMillis))
}
