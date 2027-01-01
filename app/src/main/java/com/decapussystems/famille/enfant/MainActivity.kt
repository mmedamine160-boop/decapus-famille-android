package com.decapussystems.famille.enfant

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONObject

/**
 * Ecran unique :
 *  - si l'appareil n'est pas encore appaire, affiche un petit formulaire natif
 *    pour saisir le code d'association (meme API /api/pair que le site web) ;
 *  - une fois appaire, affiche l'application web DECAPUS Famille (cote enfant)
 *    dans une WebView, avec la session injectee automatiquement, et demarre le
 *    service de localisation en arriere-plan qui tourne independamment de
 *    cette WebView (donc meme app fermee/telephone verrouille).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var root: LinearLayout
    private var webView: WebView? = null

    // Empeche d'empiler plusieurs fois le meme dialogue d'autorisation : sans
    // cette protection, onResume() (qui s'execute a CHAQUE fois que l'activite
    // redevient visible, y compris juste apres onCreate(), pas seulement au
    // retour des reglages) pouvait recreer un nouveau dialogue identique
    // par-dessus un precedent jamais ferme, donnant l'impression que le
    // bouton "Continuer" ne faisait plus rien.
    private var activeSetupDialog: AlertDialog? = null

    private val requestPermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            onForegroundPermissionsResult()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        setContentView(root)

        if (prefs.getString(KEY_TOKEN, null) != null) {
            showWebView()
            ensureForegroundPermissions()
        } else {
            showPairingUi()
        }
    }

    override fun onResume() {
        super.onResume()
        // Si on revient des reglages systeme (apres avoir autorise la
        // localisation en arriere-plan, la batterie, l'administrateur de
        // l'appareil ou l'accessibilite), on reprend la suite de la chaine.
        if (prefs.getString(KEY_TOKEN, null) != null && webView != null) {
            continueSetupFlow()
        }
    }

    // ---------- Ecran d'appairage ----------

    private fun showPairingUi() {
        root.removeAllViews()
        val density = resources.displayMetrics.density
        val pad = (24 * density).toInt()
        root.setPadding(pad, pad * 3, pad, pad)

        val title = TextView(this).apply {
            text = "DECAPUS Famille"
            textSize = 22f
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "Entre le code a 6 chiffres affiche dans l'application d'un parent."
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, pad, 0, pad)
        }
        val input = EditText(this).apply {
            hint = "123456"
            inputType = InputType.TYPE_CLASS_NUMBER
            gravity = Gravity.CENTER
            textSize = 20f
        }
        val status = TextView(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, pad / 2, 0, 0)
        }
        val button = Button(this).apply {
            text = "Associer cet appareil"
            setPadding(0, pad / 2, 0, 0)
        }
        button.setOnClickListener {
            val code = input.text.toString().trim()
            if (code.isEmpty()) {
                status.text = "Entre le code."
                return@setOnClickListener
            }
            button.isEnabled = false
            status.text = "Connexion..."
            Thread {
                val result = NetUtil.postJson("/api/pair", JSONObject().put("pairingCode", code))
                runOnUiThread {
                    val json = result.json()
                    if (result.isOk() && json != null) {
                        prefs.edit()
                            .putString(KEY_TOKEN, json.optString("token"))
                            .putString(KEY_CHILD_ID, json.optString("childId"))
                            .putString(KEY_NAME, json.optString("name"))
                            .apply()
                        showWebView()
                        ensureForegroundPermissions()
                    } else {
                        val err = json?.optString("error") ?: "Code invalide ou deja utilise."
                        status.text = err
                        button.isEnabled = true
                    }
                }
            }.start()
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(input)
        root.addView(button)
        root.addView(status)
    }

    // ---------- Vue principale (WebView vers le site DECAPUS Famille) ----------

    @SuppressLint("SetJavaScriptEnabled")
    private fun showWebView() {
        root.removeAllViews()
        val wv = WebView(this)
        webView = wv
        wv.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.setGeolocationEnabled(true)
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                injectSession()
            }
        }
        root.addView(wv)
        wv.loadUrl(API_BASE)
    }

    /** Injecte la session enfant dans localStorage, au meme format que le site web. */
    private fun injectSession() {
        val token = prefs.getString(KEY_TOKEN, null) ?: return
        val childId = prefs.getString(KEY_CHILD_ID, null) ?: return
        val name = prefs.getString(KEY_NAME, "") ?: ""

        val session = JSONObject()
            .put("mode", "child")
            .put("token", token)
            .put("childId", childId)
            .put("name", name)

        // JSONObject.toString() echappe deja les guillemets internes ; on
        // echappe en plus les apostrophes pour l'inserer dans une chaine JS
        // entre apostrophes simples.
        val sessionJsLiteral = session.toString().replace("\\", "\\\\").replace("'", "\\'")
        val js = """
            (function() {
                try {
                    var current = localStorage.getItem('$WEB_SESSION_LS_KEY');
                    var desired = '$sessionJsLiteral';
                    if (current !== desired) {
                        localStorage.setItem('$WEB_SESSION_LS_KEY', desired);
                        location.reload();
                    }
                } catch (e) {}
            })();
        """.trimIndent()
        webView?.evaluateJavascript(js, null)
    }

    // ---------- Permissions et service de localisation en arriere-plan ----------

    private fun ensureForegroundPermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            requestPermLauncher.launch(missing.toTypedArray())
        } else {
            onForegroundPermissionsResult()
        }
    }

    private fun onForegroundPermissionsResult() {
        val fineGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted) {
            Toast.makeText(
                this,
                "La localisation est necessaire pour ta securite. Reactive-la dans les reglages.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        continueSetupFlow()
    }

    /**
     * Enchaine, dans l'ordre, toutes les etapes necessaires au bon
     * fonctionnement de l'application : localisation en arriere-plan,
     * service de localisation, administrateur de l'appareil (verrouillage
     * a distance) et service d'accessibilite (blocage d'applications).
     * Chaque etape qui necessite un ecran systeme (Reglages) s'arrete la et
     * sera reprise automatiquement par onResume() quand l'enfant reviendra
     * dans l'application.
     */
    private fun continueSetupFlow() {
        // Si un dialogue d'autorisation est deja a l'ecran (ex. : onResume()
        // vient de se redeclencher alors que l'enfant n'a pas encore repondu
        // au precedent), on ne fait rien de plus : on attend sa reponse au
        // lieu d'empiler un second dialogue identique par-dessus.
        if (activeSetupDialog?.isShowing == true) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bgGranted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (!bgGranted) {
                showBackgroundLocationDialog()
                return
            }
        }
        // IMPORTANT : on demarre le service AVANT de proposer l'exemption de
        // batterie. requestIgnoreBatteryOptimizations() ouvre un ecran systeme
        // (startActivity), ce qui fait passer MainActivity en arriere-plan.
        // Sur Android 12+ (et surtout Android 14, cible ici), demarrer un
        // foreground service alors que l'appli n'est plus clairement au
        // premier plan peut etre refuse par le systeme
        // (ForegroundServiceStartNotAllowedException), et le service plante
        // silencieusement avant meme d'afficher sa notification. En demarrant
        // le service en tout premier, pendant que l'appli est encore
        // certainement au premier plan, on evite ce probleme.
        startLocationService()
        requestIgnoreBatteryOptimizations()

        if (!isDeviceAdminActive()) {
            showDeviceAdminDialog()
            return
        }
        if (!isAccessibilityServiceEnabled()) {
            showAccessibilityDialog()
            return
        }
    }

    // ---------- Administrateur de l'appareil (verrouillage a distance) ----------

    private fun isDeviceAdminActive(): Boolean {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isAdminActive(DecapusDeviceAdminReceiver.componentName(this))
    }

    private fun showDeviceAdminDialog() {
        if (isFinishing) return
        activeSetupDialog = AlertDialog.Builder(this)
            .setTitle("Autorisation pour le verrouillage d'ecran")
            .setMessage(
                "Pour que tes parents puissent verrouiller ton ecran a distance pour " +
                    "ta securite, active DECAPUS Famille comme administrateur de " +
                    "l'appareil sur l'ecran suivant."
            )
            .setCancelable(false)
            .setPositiveButton("Continuer") { _, _ ->
                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                    putExtra(
                        DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                        DecapusDeviceAdminReceiver.componentName(this@MainActivity)
                    )
                    putExtra(
                        DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        "Permet a tes parents de verrouiller l'ecran a distance pour ta securite."
                    )
                }
                try {
                    startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(
                        this,
                        "Impossible d'ouvrir l'ecran d'administration de l'appareil.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .show()
    }

    // ---------- Service d'accessibilite (blocage d'applications) ----------

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expected = "$packageName/${AppBlockAccessibilityService::class.java.canonicalName}"
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    private fun showAccessibilityDialog() {
        if (isFinishing) return
        activeSetupDialog = AlertDialog.Builder(this)
            .setTitle("Une derniere etape : blocage d'applications")
            .setMessage(
                "Pour que tes parents puissent bloquer certaines applications si " +
                    "besoin, active le service \"DECAPUS Famille\" dans les " +
                    "parametres d'accessibilite sur l'ecran suivant."
            )
            .setCancelable(false)
            .setPositiveButton("Continuer") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (_: Exception) {
                    Toast.makeText(
                        this,
                        "Impossible d'ouvrir les parametres d'accessibilite.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .show()
    }

    private fun showBackgroundLocationDialog() {
        if (isFinishing) return
        activeSetupDialog = AlertDialog.Builder(this)
            .setTitle("Une derniere autorisation")
            .setMessage(
                "Pour que tes parents puissent te localiser meme quand l'application " +
                    "est fermee, choisis \"Autoriser tout le temps\" sur l'ecran suivant."
            )
            .setCancelable(false)
            .setPositiveButton("Continuer") { _, _ ->
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)
                )
                startActivity(intent)
            }
            .show()
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            try {
                val intent = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } catch (_: Exception) {
                // Certains constructeurs (ex. certains MIUI/EMUI) bloquent cette
                // action ; ce n'est pas bloquant pour le fonctionnement de base.
            }
        }
    }

    private fun startLocationService() {
        val intent = Intent(this, LocationForegroundService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (e: Exception) {
            // Si le systeme refuse de demarrer le service a ce moment precis
            // (rare, mais possible sur certains constructeurs/etats), on ne
            // plante pas l'application : on reessaiera au prochain onResume()
            // (par ex. si l'enfant rouvre l'app).
            Toast.makeText(
                this,
                "Le partage de position en arriere-plan n'a pas pu demarrer. Rouvre l'application pour reessayer.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
