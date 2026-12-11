package com.warrio.app.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.warrio.app.ui.claim.WarrantyClaimStatus
import com.warrio.app.ui.claim.WarrantyClaimUiModel
import com.warrio.app.ui.customer.WalletProductUiModel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class AccountCloudSnapshot(
    val products: List<WalletProductUiModel>,
    val claims: List<WarrantyClaimUiModel>,
)

class FirebaseAccountDataRepository(
    private val firestore: FirebaseFirestore,
) {
    internal suspend fun readDigitalWarranty(
        accountId: String,
        productId: String,
    ): DigitalWarrantyStatus {
        val document = firestore.collection(USERS).document(accountId)
            .collection(WARRANTIES).document(productId)
            .get(Source.SERVER).awaitResult()

        return digitalWarrantyStatus(
            hasAuthoritativeData = !document.metadata.isFromCache && !document.metadata.hasPendingWrites(),
            exists = document.exists(),
            warrantyId = document.get("warrantyId") as? String,
            retailerId = document.get("retailerId") as? String,
            verifiedAtEpochMillis = (document.get("verifiedAt") as? Timestamp)?.toDate()?.time,
        )
    }

    suspend fun synchronize(
        accountId: String,
        localProducts: List<WalletProductUiModel>,
        localClaims: List<WarrantyClaimUiModel>,
    ): AccountCloudSnapshot {
        val user = firestore.collection(USERS).document(accountId)
        val cloudProducts = user.collection(PRODUCTS).get().awaitResult().documents.mapNotNull { doc ->
            val name = doc.getString("name")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            WalletProductUiModel(
                id = doc.id,
                name = name,
                brand = doc.getString("brand").orEmpty(),
                modelNumber = doc.getString("modelNumber").orEmpty(),
                serialNumber = doc.getString("serialNumber").orEmpty(),
                purchaseDate = doc.getString("purchaseDate").orEmpty(),
                warrantyMonths = (doc.getLong("warrantyMonths") ?: 0L).toInt(),
            )
        }
        val cloudClaims = user.collection(CLAIMS).get().awaitResult().documents.mapNotNull { doc ->
            val productId = doc.getString("productId")?.takeIf(String::isNotBlank)
                ?: return@mapNotNull null
            WarrantyClaimUiModel(
                id = doc.id,
                productId = productId,
                description = doc.getString("description").orEmpty(),
                status = runCatching {
                    WarrantyClaimStatus.valueOf(doc.getString("status").orEmpty())
                }.getOrDefault(WarrantyClaimStatus.SUBMITTED),
                submittedAtEpochMillis = doc.getLong("submittedAtEpochMillis") ?: 0L,
            )
        }

        val mergedProducts = (localProducts + cloudProducts).distinctBy { it.id }
        val mergedClaims = (localClaims + cloudClaims).distinctBy { it.id }
        val writes = mergedProducts.map { product ->
            user.collection(PRODUCTS).document(product.id).set(product.toDocument())
        } + mergedClaims.map { claim ->
            user.collection(CLAIMS).document(claim.id).set(claim.toDocument())
        }
        writes.forEach { it.awaitResult() }
        return AccountCloudSnapshot(mergedProducts, mergedClaims)
    }

    private fun WalletProductUiModel.toDocument() = mapOf(
        "name" to name,
        "brand" to brand,
        "modelNumber" to modelNumber,
        "serialNumber" to serialNumber,
        "purchaseDate" to purchaseDate,
        "warrantyMonths" to warrantyMonths,
    )

    private fun WarrantyClaimUiModel.toDocument() = mapOf(
        "productId" to productId,
        "description" to description,
        "status" to status.name,
        "submittedAtEpochMillis" to submittedAtEpochMillis,
    )

    private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitResult(): T =
        suspendCancellableCoroutine { continuation ->
            addOnCompleteListener { task ->
                if (!continuation.isActive) return@addOnCompleteListener
                if (task.isSuccessful) {
                    @Suppress("UNCHECKED_CAST")
                    continuation.resume(task.result as T)
                } else {
                    continuation.resumeWith(
                        Result.failure(task.exception ?: IllegalStateException("Firestore request failed")),
                    )
                }
            }
        }

    private companion object {
        const val USERS = "users"
        const val PRODUCTS = "products"
        const val CLAIMS = "claims"
        const val WARRANTIES = "warranties"
    }
}
