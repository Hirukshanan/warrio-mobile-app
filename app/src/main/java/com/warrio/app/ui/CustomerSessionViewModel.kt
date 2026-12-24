package com.warrio.app.ui

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.warrio.app.ui.customer.WalletProductUiModel
import com.warrio.app.ui.document.DocumentAttachmentUiModel

/** Activity-scoped state: survives rotation, but is never persisted to disk. */
internal class CustomerSessionViewModel : ViewModel() {
    private var accountId: String? = null
    val selectedProduct = mutableStateOf<WalletProductUiModel?>(null)
    val productDocuments = mutableStateMapOf<String, List<DocumentAttachmentUiModel>>()

    fun bindAccount(accountId: String?) {
        if (this.accountId != accountId) resetForAccount(accountId)
    }

    fun resetForAccount(accountId: String?) {
        selectedProduct.value = null
        productDocuments.clear()
        this.accountId = accountId
    }
}
