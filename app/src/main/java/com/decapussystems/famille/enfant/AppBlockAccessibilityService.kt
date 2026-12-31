package com.decapussystems.famille.enfant

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import org.json.JSONArray

/**
 * Service d'accessibilite dont le seul role est de detecter quand une
 * application que les parents ont bloquee passe au premier plan, et de
 * ramener aussitot l'enfant a l'ecran d'accueil (GLOBAL_ACTION_HOME).
 *
 * La liste des applications actuellement bloquees est mise a jour en
 * continu par LocationForegroundService (sondage de /api/remote toutes
 * les ~15s) et stockee dans des SharedPreferences partagees — ce service
 * ne fait aucun appel reseau lui-meme, il se contente de lire cette liste
 * a chaque evenement.
 */
class AppBlockAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return // ne jamais se bloquer soi-meme

        if (isBlocked(pkg)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    override fun onInterrupt() {}

    private fun isBlocked(pkg: String): Boolean {
        val prefs = getSharedPreferences(BLOCK_PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_BLOCKED_PACKAGES, null) ?: return false
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).any { arr.getString(it) == pkg }
        } catch (_: Exception) {
            false
        }
    }
}
