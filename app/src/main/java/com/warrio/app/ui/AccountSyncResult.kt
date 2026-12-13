package com.warrio.app.ui

import com.warrio.app.data.AccountCloudSnapshot
import com.warrio.app.data.mergeWalletProducts
import com.warrio.app.ui.claim.WarrantyClaimUiModel
import com.warrio.app.ui.customer.WalletProductUiModel

internal fun applyAccountSyncResultIfCurrent(
    accountId: String,
    loadRequest: Int,
    activeAccountId: String?,
    activeLoadRequest: Int,
    authenticatedAccountId: String?,
    snapshot: AccountCloudSnapshot,
    walletProducts: MutableList<WalletProductUiModel>,
    productClaims: MutableMap<String, List<WarrantyClaimUiModel>>,
    persist: (List<WalletProductUiModel>, List<WarrantyClaimUiModel>) -> Unit,
    scheduleReminder: (WalletProductUiModel) -> Unit,
): Boolean {
    if (activeAccountId != accountId || activeLoadRequest != loadRequest ||
        authenticatedAccountId != accountId
    ) return false

    // Preserve records added while the background cloud read was in progress.
    val mergedProducts = mergeWalletProducts(walletProducts.toList(), snapshot.products)
    val mergedClaims = mergeAccountRecords(productClaims.values.flatten(), snapshot.claims) { it.id }
    walletProducts.clear()
    walletProducts.addAll(mergedProducts)
    productClaims.clear()
    productClaims.putAll(mergedClaims.groupBy { it.productId })
    persist(mergedProducts, mergedClaims)
    mergedProducts.forEach(scheduleReminder)
    return true
}
