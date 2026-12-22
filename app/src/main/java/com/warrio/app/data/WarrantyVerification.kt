package com.warrio.app.data

import com.warrio.app.product.ManualProductValidator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

internal enum class CoverageStatus { ACTIVE, EXPIRED }

internal data class WarrantyVerification(
    val warrantyId: String,
    val name: String,
    val brand: String,
    val purchaseDate: String,
    val warrantyMonths: Int,
    val expiryDate: String,
    val status: CoverageStatus,
)

private val issuedId = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

internal fun isIssuedWarrantyId(value: String) = issuedId.matches(value)

internal suspend fun requestWarrantyVerification(
    warrantyId: String,
    call: suspend (String, Map<String, String>) -> Map<*, *>,
): WarrantyVerification {
    require(isIssuedWarrantyId(warrantyId))
    val data = call("verifyWarranty", mapOf("warrantyId" to warrantyId))
    check(data["warrantyId"] == warrantyId)
    val name = data.requiredText("name")
    val brand = data.requiredText("brand")
    val purchase = data.requiredText("purchaseDate")
    val months = (data["warrantyMonths"] as? Number)?.toDouble() ?: error("Missing warranty term")
    check(months in 1.0..120.0 && months == months.toInt().toDouble())
    val term = months.toInt()
    check(ManualProductValidator.validate(name, brand, purchase, term.toString()).isValid)
    val expiry = data.requiredText("expiryDate")
    // Check calendar consistency, but leave today's date and coverage status to the server.
    val utc = TimeZone.getTimeZone("UTC")
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = utc }
    val end = Calendar.getInstance(utc, Locale.ROOT).apply {
        time = checkNotNull(format.parse(purchase))
        add(Calendar.MONTH, term)
    }
    check(format.format(end.time) == expiry)
    val status = CoverageStatus.entries.singleOrNull { it.name == data["status"] }
        ?: error("Unknown coverage status")
    return WarrantyVerification(warrantyId, name, brand, purchase, term, expiry, status)
}
