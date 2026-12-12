package com.warrio.app.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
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
        val user = firestore.collection(USERS).document(accountId)
        val warranty = user.collection(WARRANTIES).document(productId).get(Source.SERVER).awaitResult()
        val hasServerWarranty = warranty.isAuthoritative()
        val serverProduct = if (hasServerWarranty && warranty.exists()) {
            user.collection(PRODUCTS).document(productId).get(Source.SERVER).awaitResult()
                .takeIf { it.isAuthoritative() }
                ?.toWalletProduct()
        } else {
            null
        }

        return digitalWarrantyStatus(
            hasAuthoritativeData = hasServerWarranty,
            exists = warranty.exists(),
            warrantyId = warranty.get("warrantyId") as? String,
            retailerId = warranty.get("retailerId") as? String,
            verifiedAtEpochMillis = (warranty.get("verifiedAt") as? Timestamp)?.toDate()?.time,
            serverProduct = serverProduct,
        )
    }

    suspend fun synchronize(
        accountId: String,
        localProducts: List<WalletProductUiModel>,
        localClaims: List<WarrantyClaimUiModel>,
    ): AccountCloudSnapshot {
        val user = firestore.collection(USERS).document(accountId)
        val products = user.collection(PRODUCTS)
        val cloudDocuments = products.get(Source.SERVER).awaitResult().documents
        val cloudProductIds = cloudDocuments.mapTo(mutableSetOf()) { it.id }
        val cloudProducts = cloudDocuments.filter { it.isAuthoritative() }.mapNotNull { it.toWalletProduct() }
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

        val mergedClaims = (localClaims + cloudClaims).distinctBy { it.id }
        val productUploads = newWalletProducts(localProducts, cloudProductIds).map { product ->
            val reference = products.document(product.id)
            firestore.runTransaction { transaction ->
                val existing = transaction.get(reference)
                if (existing.exists()) {
                    existing.toWalletProduct() ?: product
                } else {
                    transaction.set(reference, product.toDocument())
                    product
                }
            }
        }
        val claimWrites = mergedClaims.map { claim ->
            user.collection(CLAIMS).document(claim.id).set(claim.toDocument())
        }
        val uploadedProducts = productUploads.map { it.awaitResult() }
        claimWrites.forEach { it.awaitResult() }
        val mergedProducts = mergeWalletProducts(localProducts, cloudProducts + uploadedProducts)
        return AccountCloudSnapshot(mergedProducts, mergedClaims)
    }

    private fun DocumentSnapshot.isAuthoritative() = !metadata.isFromCache && !metadata.hasPendingWrites()

    private fun DocumentSnapshot.toWalletProduct(): WalletProductUiModel? {
        val name = getString("name")?.takeIf(String::isNotBlank) ?: return null
        return WalletProductUiModel(
            id = id,
            name = name,
            brand = getString("brand").orEmpty(),
            modelNumber = getString("modelNumber").orEmpty(),
            serialNumber = getString("serialNumber").orEmpty(),
            purchaseDate = getString("purchaseDate").orEmpty(),
            warrantyMonths = (getLong("warrantyMonths") ?: 0L).toInt(),
        )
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

internal fun mergeWalletProducts(
    localProducts: List<WalletProductUiModel>,
    cloudProducts: List<WalletProductUiModel>,
): List<WalletProductUiModel> = (localProducts + cloudProducts).associateBy { it.id }.values.toList()

internal fun newWalletProducts(
    localProducts: List<WalletProductUiModel>,
    cloudProductIds: Set<String>,
): List<WalletProductUiModel> = localProducts.filterNot { it.id in cloudProductIds }
