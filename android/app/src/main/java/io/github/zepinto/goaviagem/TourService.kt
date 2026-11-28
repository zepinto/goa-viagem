package io.github.zepinto.goaviagem

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.io.IOException
import java.util.Locale

/**
 * The tour: a foreground service that keeps GPS on while the phone is locked, checks the
 * geofences (one circle per point) on every fix, and plays the point's MP3 on arrival.
 * Falls back to the phone's text-to-speech when a point has no MP3.
 */
class TourService : Service(), LocationListener {

    companion object {
        const val ACTION_START = "start"
        const val ACTION_END = "end"
        const val ACTION_PLAY = "play"
        const val ACTION_STOP_AUDIO = "stopAudio"
        const val ACTION_SIM_FIX = "simFix"
        const val EXTRA_ID = "id"
        const val EXTRA_LAT = "lat"
        const val EXTRA_LON = "lon"

        /** Readings worse than this (metres) never trigger a point. */
        const val MAX_ACCURACY = 60f
        private const val NOTIF_ID = 1
        private const val CHANNEL = "tour"

        fun send(ctx: Context, action: String, fill: Intent.() -> Unit = {}) {
            val i = Intent(ctx, TourService::class.java).setAction(action).apply(fill)
            if (action == ACTION_END) ctx.startService(i) else ContextCompat.startForegroundService(ctx, i)
        }
    }

    private val tour by lazy { (application as GoaApp).tour }
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Waypoint>()
    private var current: Waypoint? = null
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeak: Waypoint? = null
    private var focus: AudioFocusRequest? = null
    private var foreground = false
    private var listening = false
    private var lastGpsFix = 0L
    private val mp3s: Set<String> by lazy { (assets.list("audio") ?: emptyArray()).toSet() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_END) {
            endTour()
            return START_NOT_STICKY
        }
        ensureForeground()
        when (action) {
            ACTION_START -> startTour()
            ACTION_PLAY -> tour.byId(intent.getStringExtra(EXTRA_ID))?.let { w ->
                if (current?.id == w.id) stopAudio(false) else play(w, manual = true)
            }
            ACTION_STOP_AUDIO -> { queue.clear(); stopAudio(false) }
            ACTION_SIM_FIX -> onFix(intent.getDoubleExtra(EXTRA_LAT, 0.0), intent.getDoubleExtra(EXTRA_LON, 0.0), 5f, true)
            else -> if (!TourState.ui.value.running) startTour()
        }
        return START_NOT_STICKY
    }

    // ---------- Foreground and notification ----------

    private fun hasLocation() =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun ensureForeground() {
        if (foreground) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Audioguia", NotificationManager.IMPORTANCE_LOW))
        var type = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            if (hasLocation()) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        }
        ServiceCompat.startForeground(this, NOTIF_ID, notification(), type)
        foreground = true
    }

    private fun notification(): Notification {
        val ui = TourState.ui.value
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun action(a: String, req: Int) = PendingIntent.getService(
            this, req, Intent(this, TourService::class.java).setAction(a),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_tour)
            .setContentTitle(tour.title.ifEmpty { getString(R.string.app_name) })
            .setContentText(ui.status)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (current != null) b.addAction(0, "Parar áudio", action(ACTION_STOP_AUDIO, 1))
        b.addAction(0, "Terminar", action(ACTION_END, 2))
        return b.build()
    }

    private fun setStatus(text: String) {
        TourState.update { it.copy(status = text, currentId = current?.id) }
        if (foreground) getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification())
    }

    private fun setGps(text: String) = TourState.update { it.copy(gps = text) }

    // ---------- Tour ----------

    private fun startTour() {
        if (TourState.ui.value.running) return
        TourState.update { it.copy(running = true) }
        listen()
        val intro = tour.intro
        if (intro != null && intro.id !in TourState.ui.value.played) play(intro, manual = true)
        else setStatus("A caminho do próximo ponto")
    }

    private fun endTour() {
        queue.clear()
        stopAudio(true)
        unlisten()
        TourState.update { it.copy(running = false, currentId = null, status = "À espera de localização", gps = "GPS: sem sinal") }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foreground = false
        stopSelf()
    }

    override fun onDestroy() {
        queue.clear()
        stopAudio(true)
        unlisten()
        tts?.shutdown()
        tts = null
        TourState.update { it.copy(running = false, currentId = null) }
        super.onDestroy()
    }

    // ---------- Location ----------

    private fun listen() {
        if (listening) return
        if (!hasLocation()) { setGps("Localização recusada: autorizem nas definições"); return }
        val lm = getSystemService(LocationManager::class.java)
        try {
            val providers = lm.allProviders
            if (LocationManager.GPS_PROVIDER in providers)
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 0f, this, Looper.getMainLooper())
            if (LocationManager.NETWORK_PROVIDER in providers)
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 0f, this, Looper.getMainLooper())
            listening = true
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) setGps("Liguem a localização do telemóvel")
        } catch (e: SecurityException) {
            setGps("Localização recusada: autorizem nas definições")
        }
    }

    private fun unlisten() {
        if (!listening) return
        getSystemService(LocationManager::class.java).removeUpdates(this)
        listening = false
    }

    override fun onLocationChanged(loc: Location) {
        if (TourState.ui.value.simulate) return
        val now = SystemClock.elapsedRealtime()
        if (loc.provider == LocationManager.GPS_PROVIDER) lastGpsFix = now
        else if (now - lastGpsFix < 10_000) return // a recent GPS fix beats the network one
        onFix(loc.latitude, loc.longitude, if (loc.hasAccuracy()) loc.accuracy else 999f, false)
    }

    override fun onProviderDisabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER) setGps("Liguem a localização do telemóvel")
    }

    override fun onProviderEnabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER) setGps("GPS: à procura de sinal")
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}

    private fun onFix(lat: Double, lon: Double, acc: Float, simulated: Boolean) {
        TourState.update {
            it.copy(fix = Fix(lat, lon, acc, simulated), gps = "GPS: ±${acc.toInt()} m" + if (simulated) " (simulado)" else "")
        }
        if (!TourState.ui.value.running || acc > MAX_ACCURACY) return
        val w = pickTrigger(lat, lon, tour.geofenced, TourState.ui.value.played) ?: return
        if (current?.id != w.id && queue.none { it.id == w.id }) buzz()
        play(w, manual = false)
    }

    private fun buzz() {
        val v = getSystemService(Vibrator::class.java) ?: return
        v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 120, 120, 120), -1))
    }

    // ---------- Audio ----------

    private fun play(w: Waypoint, manual: Boolean) {
        if (current != null && !manual) {
            if (current?.id != w.id && queue.none { it.id == w.id }) queue.addLast(w)
            return
        }
        stopAudio(true)
        current = w
        TourState.setPlayed(this, TourState.ui.value.played + w.id)
        setStatus("A ouvir: ${w.name}")
        requestFocus()
        if ("${w.id}.mp3" !in mp3s) { speak(w); return }
        try {
            val mp = MediaPlayer()
            assets.openFd("audio/${w.id}.mp3").use { afd -> mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length) }
            mp.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
            mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            mp.setOnCompletionListener { finished(w) }
            mp.setOnErrorListener { _, _, _ -> finished(w); true }
            mp.prepare()
            mp.start()
            player = mp
        } catch (e: IOException) {
            speak(w)
        }
    }

    private fun speak(w: Waypoint) {
        val t = tts
        if (t == null) {
            pendingSpeak = w
            tts = TextToSpeech(this) { status ->
                main.post {
                    ttsReady = status == TextToSpeech.SUCCESS
                    if (ttsReady) {
                        tts?.language = Locale("pt", "PT")
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(id: String) {}
                            override fun onDone(id: String) = utteranceEnded(id)
                            @Deprecated("Deprecated in Java")
                            override fun onError(id: String) = utteranceEnded(id)
                        })
                    }
                    val p = pendingSpeak
                    pendingSpeak = null
                    if (p != null && current?.id == p.id) if (ttsReady) say(p) else finished(p)
                }
            }
            return
        }
        if (ttsReady) say(w) else pendingSpeak = w
    }

    private fun say(w: Waypoint) {
        // Speak sentence groups well under the engine's input limit.
        val chunks = mutableListOf<String>()
        val sb = StringBuilder()
        for (s in w.text.split(Regex("(?<=[.!?])\\s+"))) {
            if (sb.length + s.length > 1500 && sb.isNotEmpty()) { chunks += sb.toString(); sb.clear() }
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(s)
        }
        if (sb.isNotEmpty()) chunks += sb.toString()
        chunks.forEachIndexed { i, c ->
            tts?.speak(c, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "${w.id}|$i|${chunks.size}")
        }
    }

    private fun utteranceEnded(utteranceId: String) {
        val parts = utteranceId.split('|')
        if (parts.size != 3 || parts[1].toInt() != parts[2].toInt() - 1) return
        main.post { tour.byId(parts[0])?.let { finished(it) } }
    }

    private fun finished(w: Waypoint) {
        if (current?.id != w.id) return
        player?.release()
        player = null
        current = null
        val next = queue.removeFirstOrNull()
        if (next != null) { play(next, manual = false); return }
        abandonFocus()
        setStatus("A caminho do próximo ponto")
    }

    private fun stopAudio(silent: Boolean) {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        tts?.stop()
        pendingSpeak = null
        current = null
        abandonFocus()
        if (!silent) setStatus("Em pausa. Continuem a andar.")
        else TourState.update { it.copy(currentId = null) }
    }

    private fun requestFocus() {
        val am = getSystemService(AudioManager::class.java)
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> player?.takeIf { it.isPlaying }?.pause()
                    AudioManager.AUDIOFOCUS_GAIN -> player?.takeIf { !it.isPlaying }?.start()
                }
            }
            .build()
        am.requestAudioFocus(req)
        focus = req
    }

    private fun abandonFocus() {
        focus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focus = null
    }
}
