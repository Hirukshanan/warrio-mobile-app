package com.warrio.app.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.warrio.app.product.ManualProductValidator
import com.warrio.app.ui.customer.WalletProductUiModel

internal data class WarrantyTarget(val customerId: String, val productId: String) {
    fun parameters() = mapOf("customerId" to customerId, "productId" to productId)
}

internal sealed interface WarrantyLookup {
    data class Review(val product: WalletProductUiModel, val version: String) : WarrantyLookup
    data class Issued(val warrantyId: String) : WarrantyLookup
}

internal interface RetailerRepository {
    suspend fun hasAccess(): Boolean
    suspend fun review(target: WarrantyTarget): WarrantyLookup
    suspend fun issue(target: WarrantyTarget, version: String): String
    suspend fun verifyWarranty(warrantyId: String): WarrantyVerification
}

internal class FirebaseRetailerRepository(
    private val functions: FirebaseFunctions,
    private val auth: FirebaseAuth,
    private val accountId: String,
) : RetailerRepository {
    override suspend fun hasAccess() = call("getRetailerAccess")["active"] == true

    override suspend fun review(target: WarrantyTarget) =
        parseWarrantyLookup(target.productId, call("reviewWarrantyProduct", target.parameters()))

    override suspend fun issue(target: WarrantyTarget, version: String): String =
        call("issueWarranty", target.parameters() + ("version" to version)).requiredText("warrantyId")

    override suspend fun verifyWarranty(warrantyId: String) =
        requestWarrantyVerification(warrantyId, ::call)

    private suspend fun call(name: String, data: Map<String, String> = emptyMap()): Map<*, *> {
        check(auth.currentUser?.uid == accountId)
        val result = functions.getHttpsCallable(name).call(data).awaitResult()
        check(auth.currentUser?.uid == accountId)
        return result.data as? Map<*, *> ?: error("Invalid warranty response")
    }
}

internal fun Map<*, *>.requiredText(field: String) =
    (get(field) as? String)?.takeIf { it.isNotBlank() } ?: error("Incomplete warranty response")

internal fun parseWarrantyLookup(productId: String, data: Map<*, *>): WarrantyLookup {
    if ("warrantyId" in data) return WarrantyLookup.Issued(data.requiredText("warrantyId"))
    val name = data.requiredText("name")
    val brand = data.requiredText("brand")
    val date = data.requiredText("purchaseDate")
    val months = data["warrantyMonths"].toString()
    require(ManualProductValidator.validate(name, brand, date, months).isValid)
    return WarrantyLookup.Review(
        product = WalletProductUiModel(
            id = productId,
            name = name,
            brand = brand,
            modelNumber = data["modelNumber"] as? String ?: "",
            serialNumber = data["serialNumber"] as? String ?: "",
            purchaseDate = date,
            warrantyMonths = months.toInt(),
        ),
        version = data.requiredText("version"),
    )
}

internal fun warrantyErrorMessage(error: Exception): String =
    when ((error as? FirebaseFunctionsException)?.code) {
        FirebaseFunctionsException.Code.UNAUTHENTICATED -> "Sign in again to manage warranties."
        FirebaseFunctionsException.Code.PERMISSION_DENIED ->
            "Access denied. Check the IDs and ask an administrator to confirm your assignment."
        FirebaseFunctionsException.Code.FAILED_PRECONDITION ->
            "The product needs a new review. Confirm the details with an administrator."
        FirebaseFunctionsException.Code.ALREADY_EXISTS -> "Another retailer already issued this warranty."
        FirebaseFunctionsException.Code.INVALID_ARGUMENT -> "Check the customer and product IDs."
        else -> "Could not confirm warranty status. Check your connection and look up the product again."
    }
