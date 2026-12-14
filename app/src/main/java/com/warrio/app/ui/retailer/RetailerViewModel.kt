package com.warrio.app.ui.retailer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.warrio.app.data.RetailerRepository
import com.warrio.app.data.WarrantyLookup
import com.warrio.app.data.WarrantyTarget
import com.warrio.app.data.warrantyErrorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class RetailerState(
    val customerId: String = "",
    val productId: String = "",
    val result: WarrantyLookup? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

internal class RetailerViewModel(private val repository: RetailerRepository) : ViewModel() {
    var state by mutableStateOf(RetailerState())
        private set

    fun edit(customerId: String, productId: String) {
        if (!state.loading) state = RetailerState(customerId, productId)
    }

    fun lookUp() {
        viewModelScope.launch { request(issue = false) }
    }

    fun issue() {
        viewModelScope.launch { request(issue = true) }
    }

    internal suspend fun request(issue: Boolean) {
        val current = state
        if (current.loading || current.result is WarrantyLookup.Issued) return
        val review = current.result as? WarrantyLookup.Review
        if (issue != (review != null)) return
        val target = WarrantyTarget(current.customerId.trim(), current.productId.trim())
        if (!validId(target.customerId) || !validId(target.productId)) {
            state = current.copy(error = "Enter valid customer and product IDs, without path separators.")
            return
        }
        state = RetailerState(target.customerId, target.productId, review, loading = true)
        try {
            val result = if (review == null) {
                repository.review(target)
            } else {
                WarrantyLookup.Issued(repository.issue(target, review.version))
            }
            state = state.copy(result = result, loading = false)
        } catch (cancelled: CancellationException) {
            state = state.copy(loading = false)
            throw cancelled
        } catch (error: Exception) {
            // A timeout may follow a successful write. Look up the server result before trying again.
            state = state.copy(loading = false, result = null, error = warrantyErrorMessage(error))
        }
    }

    private fun validId(value: String) =
        value.isNotBlank() && value != "." && value != ".." && '/' !in value &&
            !(value.startsWith("__") && value.endsWith("__")) && value.toByteArray().size <= 1500
}
