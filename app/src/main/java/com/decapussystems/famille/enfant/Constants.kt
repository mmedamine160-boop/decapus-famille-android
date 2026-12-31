package com.decapussystems.famille.enfant

// Meme serveur/API que la version web DECAPUS Famille (Vercel).
const val API_BASE = "https://decapus-famille.vercel.app"
const val PREFS_NAME = "decapus_child_prefs"
const val KEY_TOKEN = "token"
const val KEY_CHILD_ID = "childId"
const val KEY_NAME = "name"

// Doit correspondre exactement a la cle utilisee par index.html (LS_KEY) pour que
// la WebView reconnaisse la session comme si l'enfant s'etait appaire depuis le site web.
const val WEB_SESSION_LS_KEY = "decapus_famille_session_v1"

// Prefs partagees utilisees par AppBlockAccessibilityService pour savoir
// quelles applications sont actuellement bloquees par les parents (mises a
// jour par LocationForegroundService a chaque sondage des commandes).
const val BLOCK_PREFS_NAME = "decapus_block_prefs"
const val KEY_BLOCKED_PACKAGES = "blockedPackages" // chaine JSON (tableau de packageName)

