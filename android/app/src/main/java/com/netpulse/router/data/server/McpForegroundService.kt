package com.netpulse.router.data.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.netpulse.router.NetPulseApp
import com.netpulse.router.R

class McpForegroundService : Service() {

    private val channelId = "netpulse_mcp_channel"
    private val notifId = 8765

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val app = application as NetPulseApp
        if (action == ACTION_STOP) {
            app.mcpServer.stop()
            app.notifyMcpStateChanged()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val port = app.prefs.mcpPort
        val ip = LocalMcpServer.getLocalWifiIp()
        val notif = buildNotification("خادم MCP يعمل على $ip:$port")
        startForeground(notifId, notif)
        app.mcpServer.start()
        app.notifyMcpStateChanged()
        return START_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                channelId,
                getString(R.string.mcp_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.mcp_channel_desc)
            }
            mgr.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("NetPulse MCP Bridge")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_vector)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        val app = application as NetPulseApp
        app.mcpServer.stop()
        app.notifyMcpStateChanged()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.netpulse.router.MCP_START"
        const val ACTION_STOP = "com.netpulse.router.MCP_STOP"
    }
}
