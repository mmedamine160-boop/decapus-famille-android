package com.decapussystems.famille.enfant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import org.json.JSONArray
import org.json.JSONObject

/**
 * Service de premier plan (foreground service) qui continue d'envoyer la
 * position de l'enfant au serveur DECAPUS Famille meme quand l'application
 * est fermee, l'ecran verrouille ou le telephone en veille — contrairement
 * a la version web qui ne peut suivre la position que pendant que l'onglet
 * est ouvert et actif.
 *
 * Une notification permanente (discrete, priorite basse) est obligatoire sur
 * Android pour qu'un service de localisation en arriere-plan continue de
 * tourner de maniere fiable : l'enfant la voit en permanence, ce qui est
 * volontaire et transparent (coherent avec l'esprit "transparence avant
 * tout" de DECAPUS Famille).
 */
class LocationForegroundService : Service() {

    private lateinit var fusedClient: FusedLocationProviderClient
    private var callback: LocationCallback? = null
    private val pollHandler = Handler(Looper.getMainLooper())
    private var pollRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(NOTIF_ID, buildNotification())
        } catch (e: Exception) {
            // Le systeme peut refuser de demarrer un foreground service si
            // l'application n'est plus consideree au premier plan au moment
            // exact de l'appel (Android 12+). Sans ce try/catch, cette
            // exception faisait planter le service silencieusement : aucune
            // notification, aucune position envoyee, sans aucune trace visible
            // pour l'enfant ou le parent.
            stopSelf()
            return START_NOT_STICKY
        }
        startLocationUpdates()
        startCommandPolling()
        return START_STICKY
    }

    // ---------- Sondage des commandes a distance (verrouillage / blocage) ----------

    private fun startCommandPolling() {
        if (pollRunnable != null) return // deja demarre
        val runnable = object : Runnable {
            override fun run() {
                Thread { pollCommandsOnce() }.start()
                pollHandler.postDelayed(this, COMMAND_POLL_INTERVAL_MS)
            }
        }
        pollRunnable = runnable
        pollHandler.post(runnable)
    }

    private fun pollCommandsOnce() {
        val token = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_TOKEN, null)
            ?: return
        val result = NetUtil.getJson("/api/remote?resource=commands", token)
        val json = result.json() ?: return

        val commands = json.optJSONArray("commands")
        if (commands != null) {
            for (i in 0 until commands.length()) {
                val cmd = commands.optJSONObject(i) ?: continue
                val id = cmd.optString("id", null) ?: continue
                when (cmd.optString("type")) {
                    "lock_screen" -> lockScreenNow()
                    // "close_app" : l'application visee est deja ajoutee par le
                    // serveur a restrictions.blockedApps (bloquage continu, voir
                    // plus bas) — la commande elle-meme ne demande pas d'action
                    // immediate supplementaire, on la marque juste comme traitee.
                }
                markCommandDone(token, id)
            }
        }

        val restrictions = json.optJSONObject("restrictions")
        if (restrictions != null) {
            if (restrictions.optBoolean("lockActive", false)) {
                lockScreenNow()
            }
            // blockedApps est un tableau de noms de package (chaines simples),
            // pas d'objets — voir addBlockedApp() dans api/_db.js.
            val blockedApps = restrictions.optJSONArray("blockedApps") ?: JSONArray()
            getSharedPreferences(BLOCK_PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_BLOCKED_PACKAGES, blockedApps.toString())
                .apply()
        }
    }

    private fun markCommandDone(token: String, id: String) {
        // On utilise volontairement POST (et non PATCH) : certaines
        // surcouches Android (MIUI/HyperOS) empechent HttpURLConnection de
        // forcer la methode PATCH par reflexion. Le serveur accepte ce repli
        // explicitement pour cette raison (voir api/remote.js).
        NetUtil.postJson(
            "/api/remote",
            JSONObject().put("resource", "commands").put("id", id),
            token
        )
    }

    private fun lockScreenNow() {
        try {
            val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val admin = DecapusDeviceAdminReceiver.componentName(this)
            if (dpm.isAdminActive(admin)) {
                dpm.lockNow()
            }
        } catch (_: Exception) {
            // Si l'administrateur de l'appareil n'est pas actif, on ne peut
            // rien faire de plus ici ; MainActivity redemandera l'activation
            // a la prochaine ouverture de l'application par l'enfant.
        }
    }

    private fun buildNotification(): Notification {
        val channelId = "decapus_location_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Partage de position DECAPUS Famille",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("DECAPUS Famille")
            .setContentText("Partage de position actif pour ta securite")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun startLocationUpdates() {
        if (callback != null) return // deja en cours (onStartCommand peut etre appele plusieurs fois)
        if (ActivityCompat.checkSelfPermission(
                this, android.Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            stopSelf()
            return
        }

        // Toutes les 15 secondes environ : suffisant pour detecter une
        // entree/sortie de zone rapidement, sans vider la batterie.
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 15_000L)
            .setMinUpdateIntervalMillis(10_000L)
            .build()

        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                sendLocationToServer(loc.latitude, loc.longitude, loc.accuracy.toDouble())
            }
        }
        callback = cb
        fusedClient.requestLocationUpdates(request, cb, mainLooper)
    }

    private fun sendLocationToServer(lat: Double, lng: Double, accuracy: Double) {
        val token = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_TOKEN, null)
            ?: return
        Thread {
            val body = JSONObject()
                .put("lat", lat)
                .put("lng", lng)
                .put("accuracy", accuracy)
            // Best-effort : un echec ponctuel (pas de reseau un instant) ne doit
            // jamais faire planter le service, il reessaiera a la prochaine position.
            NetUtil.postJson("/api/location", body, token)
        }.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        callback?.let { fusedClient.removeLocationUpdates(it) }
        pollRunnable?.let { pollHandler.removeCallbacks(it) }
        pollRunnable = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIF_ID = 4821
        const val COMMAND_POLL_INTERVAL_MS = 15_000L
    }
}
