package com.decapussystems.famille.enfant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Relance automatiquement le partage de position apres un redemarrage du
 * telephone, si l'appareil est deja appaire — sans que l'enfant ait besoin
 * de rouvrir l'application manuellement.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_TOKEN, null) == null) return

        val serviceIntent = Intent(context, LocationForegroundService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        } catch (e: Exception) {
            // Ne jamais planter sur un BroadcastReceiver : au pire, le service
            // redemarrera a la prochaine ouverture de l'application par l'enfant.
        }
    }
}
