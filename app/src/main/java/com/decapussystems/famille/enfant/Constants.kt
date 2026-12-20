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
