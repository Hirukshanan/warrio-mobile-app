package com.warrio.app.ui

import androidx.lifecycle.ViewModelStore
import com.warrio.app.ui.customer.WalletProductUiModel
import com.warrio.app.ui.document.DocumentAttachmentUiModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomerSessionViewModelTest {
    private val product = WalletProductUiModel("product-a", "Charger", "Brand", "", "", "2026-01-01", 12)
    private val document = DocumentAttachmentUiModel("receipt.pdf", "application/pdf", 1024, "content://test/receipt")

    @Test
    fun recreatedScreenUsingRetainedStoreKeepsSelectionAndProductAttachments() {
        val store = ViewModelStore()
        val original = CustomerSessionViewModel()
        store.put("customer", original)
        original.bindAccount("account-a")
        original.selectedProduct.value = product
        attachDocumentToProduct(original.productDocuments, product.id, document)

        // Android retains the activity ViewModelStore across configuration changes.
        val recreated = store.get("customer") as CustomerSessionViewModel
        recreated.bindAccount("account-a")
        assertEquals(product, recreated.selectedProduct.value)
        assertEquals(listOf(document), recreated.productDocuments[product.id])
        assertTrue(recreated.productDocuments["product-b"].isNullOrEmpty())
        store.clear()
    }

    @Test
    fun changingAccountClearsSelectionAndAttachments() {
        val model = populatedSession()
        model.bindAccount("account-b")
        assertNull(model.selectedProduct.value)
        assertTrue(model.productDocuments.isEmpty())
    }

    @Test
    fun signingOutThenSigningInToSameAccountDoesNotRestoreSessionAttachments() {
        val model = populatedSession()
        model.resetForAccount(null)
        model.bindAccount("account-a")
        assertNull(model.selectedProduct.value)
        assertTrue(model.productDocuments.isEmpty())
    }

    @Test
    fun newProcessSessionStartsEmpty() {
        populatedSession()
        val model = CustomerSessionViewModel()
        model.bindAccount("account-a")
        assertNull(model.selectedProduct.value)
        assertTrue(model.productDocuments.isEmpty())
    }

    private fun populatedSession() = CustomerSessionViewModel().apply {
        bindAccount("account-a")
        selectedProduct.value = product
        attachDocumentToProduct(productDocuments, product.id, document)
    }
}
