package com.warrio.app.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.warrio.app.R

class WarrantyExpiryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val productId = intent.getStringExtra(EXTRA_PRODUCT_ID) ?: return
        val productName = intent.getStringExtra(EXTRA_PRODUCT_NAME) ?: "Your product"
        val expiryDate = intent.getStringExtra(EXTRA_EXPIRY_DATE) ?: return
        val manager = NotificationManagerCompat.from(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                android.app.NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.warranty_reminder_channel),
                    android.app.NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(context.getString(R.string.warranty_expiry_title))
            .setContentText(context.getString(R.string.warranty_expiry_message, productName, expiryDate))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(context.getString(R.string.warranty_expiry_message, productName, expiryDate)),
            )
            .setAutoCancel(true)
            .build()
        manager.notify(productId.hashCode(), notification)
    }

    companion object {
        const val EXTRA_PRODUCT_ID = "warranty_product_id"
        const val EXTRA_PRODUCT_NAME = "warranty_product_name"
        const val EXTRA_EXPIRY_DATE = "warranty_expiry_date"
        private const val CHANNEL_ID = "warranty_expiry"
    }
}
