package com.warrio.app.ui

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.warrio.app.ui.customer.WalletProductUiModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object WarrantyReminderScheduler {
    fun schedule(context: Context, product: WalletProductUiModel) {
        val purchaseDate = runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }
                .parse(product.purchaseDate)
        }.getOrNull() ?: return
        if (product.warrantyMonths <= 0) return

        val expiry = Calendar.getInstance().apply {
            time = purchaseDate
            add(Calendar.MONTH, product.warrantyMonths)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (expiry.timeInMillis <= System.currentTimeMillis()) return

        val reminderAt = (expiry.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -7) }
        val triggerAt = reminderAt.timeInMillis.coerceAtLeast(System.currentTimeMillis() + ONE_MINUTE)
        val intent = Intent(context, WarrantyExpiryReceiver::class.java).apply {
            putExtra(WarrantyExpiryReceiver.EXTRA_PRODUCT_ID, product.id)
            putExtra(WarrantyExpiryReceiver.EXTRA_PRODUCT_NAME, product.name)
            putExtra(
                WarrantyExpiryReceiver.EXTRA_EXPIRY_DATE,
                SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(expiry.time),
            )
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            product.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        context.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
    }

    fun cancel(context: Context, productId: String) {
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            productId.hashCode(),
            Intent(context, WarrantyExpiryReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private const val ONE_MINUTE = 60_000L
}
