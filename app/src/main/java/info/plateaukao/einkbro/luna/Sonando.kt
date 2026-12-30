package info.plateaukao.einkbro.luna

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import info.plateaukao.einkbro.R

/** Vive mientras algo suena, y pone sus controles en las notificaciones y en la pantalla bloqueada. */
class Sonando : Service() {
    /** Se desconectaron los audífonos: que no salga por el parlante. */
    private val alDesconectar = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { Suena.ordenar(Suena.PAUSAR) }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        yo = this
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            avisos.createNotificationChannel(NotificationChannel(CANAL, "Video y música", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        }
        registerReceiver(alDesconectar, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        adelante()
        if (Suena.cosa == null) terminar()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        yo = null
        runCatching { unregisterReceiver(alDesconectar) }
        super.onDestroy()
    }

    /** Quitó el navegador de los recientes. */
    override fun onTaskRemoved(i: Intent?) { Suena.ordenar(Suena.QUITAR); terminar() }

    /** Cierto si Android lo dejó. */
    fun adelante() = runCatching { startForeground(AVISO, aviso()) }.isSuccess

    /** En pausa: el aviso se queda, pero ya se puede quitar. */
    fun atras() {
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_DETACH) else stopForeground(false)
        avisar()
    }

    fun avisar() { if (Suena.cosa != null) avisos.notify(AVISO, aviso()) }

    /** Android castiga al que pide el servicio y lo cierra sin haberlo puesto adelante: por eso va primero. */
    fun terminar() {
        adelante()
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE) else stopForeground(true)
        avisos.cancel(AVISO)
        stopSelf()
    }

    private val avisos get() = getSystemService(NotificationManager::class.java)

    @Suppress("DEPRECATION")
    private fun aviso(): Notification {
        val c = Suena.cosa
        val suena = c?.suena == true
        fun boton(que: String, dice: String, dibujo: Int) = Notification.Action.Builder(Icon.createWithResource(this, dibujo), dice, Suena.boton(que)).build()
        return (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CANAL) else Notification.Builder(this).setPriority(Notification.PRIORITY_LOW))
            .setSmallIcon(R.drawable.ic_luna_aviso).setContentTitle(c?.titulo ?: "Luna Web").setContentText(Suena.abajo).setLargeIcon(Suena.portada)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_TRANSPORT).setShowWhen(false).setOnlyAlertOnce(true).setOngoing(suena)
            .setContentIntent(Suena.abrirNavegador()).setDeleteIntent(Suena.boton(Suena.QUITAR))
            .addAction(boton(Suena.ATRAS, "Regresar 10 segundos", R.drawable.luna_atras10))
            .addAction(if (suena) boton(Suena.PAUSAR, "Pausar", R.drawable.luna_pausa) else boton(Suena.SEGUIR, "Seguir", R.drawable.luna_seguir))
            .addAction(boton(Suena.ADELANTE, "Adelantar 10 segundos", R.drawable.luna_adelante10))
            .setStyle(Notification.MediaStyle().setMediaSession(Suena.llaveDeSesion).setShowActionsInCompactView(0, 1, 2))
            .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
            .build()
    }

    companion object {
        var yo: Sonando? = null
            private set
        private const val CANAL = "luna_suena"
        private const val AVISO = 7171
    }
}
