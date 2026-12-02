package com.warrio.app.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class WarrantyReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val accountPreferences = context.getSharedPreferences(
            REMINDER_ACCOUNT_PREFERENCES,
            Context.MODE_PRIVATE,
        )
        val activeAccountId = accountPreferences.getString(ACTIVE_REMINDER_ACCOUNT_ID, null)
        accountIdsToRestoreAfterBoot(activeAccountId).forEach { accountId ->
            val productPreferences = context.getSharedPreferences(
                accountPreferencesFileName(accountId),
                Context.MODE_PRIVATE,
            )
            loadProducts(productPreferences).forEach { product ->
                WarrantyReminderScheduler.schedule(context, product)
            }
        }
    }
}
