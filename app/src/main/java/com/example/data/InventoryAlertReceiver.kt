package com.example.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Triggered once a day by AlarmManager.setInexactRepeating to remind the shop owner
 * about low stock and items that have not sold recently using the latest cached summary.
 */
class InventoryAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        InventoryNotifier.postFromCache(context)
    }
}
