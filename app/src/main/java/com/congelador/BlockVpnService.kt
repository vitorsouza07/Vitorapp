package com.congelador

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.FileInputStream

/**
 * VPN local: só os apps bloqueados são enviados para dentro dela,
 * e tudo o que eles tentam mandar é descartado. Nada sai do celular.
 */
class BlockVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopVpn(); stopSelf(); return START_NOT_STICKY }
        startForegroundNotice()
        restart()
        return START_STICKY
    }

    private fun restart() {
        closeTun()
        val blocked = Prefs.blocked(this).filter { it != packageName }
        if (blocked.isEmpty()) { stopVpn(); stopSelf(); return }
        val b = Builder()
            .setSession("Congelador")
            .addAddress("10.111.0.1", 32)
            .addAddress("fd00:111::1", 128)
            .addRoute("0.0.0.0", 0)
            .addRoute("::", 0)
            .setBlocking(true)
        var added = 0
        for (p in blocked) {
            try { b.addAllowedApplication(p); added++ } catch (_: Exception) { }
        }
        // Sem nenhum app válido, a VPN pegaria o celular inteiro: não liga.
        if (added == 0) { stopVpn(); stopSelf(); return }
        tun = b.establish() ?: run { stopSelf(); return }
        val fd = tun!!.fileDescriptor
        worker = Thread {
            val input = FileInputStream(fd)
            val buf = ByteArray(32767)
            try { while (!Thread.interrupted()) { if (input.read(buf) < 0) break } } catch (_: Exception) { }
        }.apply { isDaemon = true; start() }
    }

    private fun startForegroundNotice() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(NotificationChannel("fw", "Congelador", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "fw") else Notification.Builder(this))
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Congelador ativo")
            .setContentText("${Prefs.blocked(this).size} app(s) sem internet")
            .setContentIntent(pi).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    private fun closeTun() {
        worker?.interrupt(); worker = null
        try { tun?.close() } catch (_: Exception) { }
        tun = null
    }

    private fun stopVpn() {
        closeTun()
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
    }

    override fun onRevoke() { Prefs.setEnabled(this, false); stopVpn(); stopSelf() }
    override fun onDestroy() { closeTun(); super.onDestroy() }

    companion object {
        const val ACTION_STOP = "stop"
        fun start(c: Context) {
            val i = Intent(c, BlockVpnService::class.java)
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
        }
        fun stop(c: Context) = c.startService(Intent(c, BlockVpnService::class.java).setAction(ACTION_STOP))
    }
}
