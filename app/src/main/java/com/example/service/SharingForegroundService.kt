package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.SharingRepository
import com.example.model.HotspotStatus
import com.example.network.HotspotController
import com.example.network.HttpFileServer
import com.example.network.NetworkUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SharingForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var hotspotController: HotspotController
    private var httpFileServer: HttpFileServer? = null
    private var ipRefreshJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        hotspotController = HotspotController(this)
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSharingAndSelf()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                startSharing()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        ipRefreshJob?.cancel()
        hotspotController.stop()
        httpFileServer?.stop()
        httpFileServer = null
        SharingRepository.resetSession()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startSharing() {
        val notification = buildNotification(getString(R.string.hotspot_starting_badge))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (httpFileServer == null) {
            httpFileServer = HttpFileServer(
                context = applicationContext,
                filesProvider = { SharingRepository.selectedFiles.value },
                onFileDownloaded = { item, clientIp, bytesSent ->
                    SharingRepository.recordTransfer(
                        fileName = item.name,
                        clientIp = clientIp,
                        bytesSent = bytesSent,
                    )
                },
            )
        }

        val port = httpFileServer?.start(8080) ?: 8080
        val initialAddrs = NetworkUtils.findLocalIpv4Addresses()
        val initialUrl = "http://${initialAddrs.primaryIp}:$port"

        SharingRepository.updateSession { current ->
            current.copy(
                isSharing = true,
                hotspotStatus = HotspotStatus.Starting,
                port = port,
                serverUrl = initialUrl,
                alternativeUrls = initialAddrs.allIps.drop(1).map { "http://$it:$port" },
                errorMessage = null,
            )
        }

        hotspotController.start { event ->
            when (event) {
                is HotspotController.HotspotCallbackEvent.Started -> {
                    refreshNetworkAddresses(port)
                    SharingRepository.updateSession { current ->
                        current.copy(
                            isSharing = true,
                            hotspotStatus = HotspotStatus.Active(
                                ssid = event.ssid,
                                password = event.password,
                            ),
                        )
                    }
                    // SoftAP interface IP often appears a few hundred ms after onStarted
                    ipRefreshJob?.cancel()
                    ipRefreshJob = serviceScope.launch {
                        delay(500)
                        refreshNetworkAddresses(port)
                        delay(1200)
                        refreshNetworkAddresses(port)
                    }
                }

                is HotspotController.HotspotCallbackEvent.Failed -> {
                    refreshNetworkAddresses(port)
                    SharingRepository.updateSession { current ->
                        current.copy(
                            isSharing = true,
                            hotspotStatus = HotspotStatus.UnavailableFallback(event.reasonArabic),
                        )
                    }
                }

                HotspotController.HotspotCallbackEvent.Stopped -> {
                    if (SharingRepository.sessionState.value.isSharing) {
                        stopSharingAndSelf()
                    }
                }
            }
        }
    }

    private fun refreshNetworkAddresses(port: Int) {
        val addrs = NetworkUtils.findLocalIpv4Addresses()
        val primaryUrl = "http://${addrs.primaryIp}:$port"
        SharingRepository.updateSession { current ->
            current.copy(
                serverUrl = primaryUrl,
                alternativeUrls = addrs.allIps.drop(1).map { "http://$it:$port" },
            )
        }
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(primaryUrl))
    }

    private fun stopSharingAndSelf() {
        ipRefreshJob?.cancel()
        hotspotController.stop()
        httpFileServer?.stop()
        httpFileServer = null
        SharingRepository.resetSession()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SharingForegroundService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(
                0,
                getString(R.string.notification_stop_action),
                stopIntent,
            )
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "quickshare_hotspot_channel"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_START = "com.example.action.START_SHARING"
        const val ACTION_STOP = "com.example.action.STOP_SHARING"

        fun start(context: Context) {
            val intent = Intent(context, SharingForegroundService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, SharingForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
