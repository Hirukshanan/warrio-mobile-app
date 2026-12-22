package com.warrio.app.ui.retailer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.functions.FirebaseFunctionsException
import com.warrio.app.data.RetailerRepository
import com.warrio.app.data.WarrantyVerification
import com.warrio.app.data.isIssuedWarrantyId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal sealed interface VerificationState {
    data object Idle : VerificationState
    data class Loading(val warrantyId: String) : VerificationState
    data class Success(val warranty: WarrantyVerification) : VerificationState
    data class Failure(val warrantyId: String, val reason: VerificationError) : VerificationState
}

internal enum class VerificationError {
    SIGN_IN_REQUIRED, ACCESS_DENIED, UNAVAILABLE, INVALID_ID, REVIEW_REQUIRED, RETRY
}

internal fun verificationError(code: String?) = when (code) {
    "UNAUTHENTICATED" -> VerificationError.SIGN_IN_REQUIRED
    "PERMISSION_DENIED" -> VerificationError.ACCESS_DENIED
    "NOT_FOUND" -> VerificationError.UNAVAILABLE
    "INVALID_ARGUMENT" -> VerificationError.INVALID_ID
    "FAILED_PRECONDITION" -> VerificationError.REVIEW_REQUIRED
    else -> VerificationError.RETRY
}

internal class WarrantyVerificationViewModel : ViewModel {
    private val lookup: suspend (String) -> WarrantyVerification

    constructor(repository: RetailerRepository) : super() {
        lookup = repository::verifyWarranty
    }

    internal constructor(scope: CoroutineScope, lookup: suspend (String) -> WarrantyVerification) : super(scope) {
        this.lookup = lookup
    }

    var state by mutableStateOf<VerificationState>(VerificationState.Idle)
        private set
    private var pending: Job? = null

    fun verify(warrantyId: String) {
        if ((state as? VerificationState.Loading)?.warrantyId == warrantyId) return
        reset()
        if (!isIssuedWarrantyId(warrantyId)) {
            state = VerificationState.Failure("", VerificationError.INVALID_ID)
            return
        }
        val loading = VerificationState.Loading(warrantyId)
        state = loading
        pending = viewModelScope.launch {
            val result = try {
                VerificationState.Success(lookup(warrantyId))
            } catch (cancelled: CancellationException) {
                if (state === loading) state = VerificationState.Idle
                throw cancelled
            } catch (error: Exception) {
                val reason = verificationError((error as? FirebaseFunctionsException)?.code?.name)
                VerificationState.Failure(warrantyId, reason)
            }
            // A previous scan may finish after a reset or a new scan, even for the same ID.
            if (state === loading) state = result
        }
    }

    fun retry() {
        val failure = state as? VerificationState.Failure ?: return
        if (failure.reason == VerificationError.RETRY) verify(failure.warrantyId)
    }

    fun reset() {
        state = VerificationState.Idle
        pending?.cancel()
        pending = null
    }
}
