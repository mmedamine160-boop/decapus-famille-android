package com.decapussystems.famille.enfant

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context

/**
 * Recepteur d'administration de l'appareil, necessaire pour pouvoir
 * verrouiller l'ecran a distance (DevicePolicyManager.lockNow()) meme
 * quand l'application n'est pas au premier plan. Ne demande que la
 * politique "force-lock" (voir res/xml/device_admin_policies.xml) : pas
 * de controle de mot de passe, pas d'effacement des donnees.
 */
class DecapusDeviceAdminReceiver : DeviceAdminReceiver() {
    companion object {
        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, DecapusDeviceAdminReceiver::class.java)
    }
}
