package com.example.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.DownloadItem
import com.example.util.UrlUtils

class DownloadNotificationHelper(private val context: Context) {

    private val notificationManager = NotificationManagerCompat.from(context)

    init {
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val sysManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val progressChannel = NotificationChannel(
                CHANNEL_PROGRESS,
                context.getString(R.string.download_notif_channel_progress),
                NotificationManager.IMPORTANCE_LOW,
            )
            val doneChannel = NotificationChannel(
                CHANNEL_COMPLETED,
                context.getString(R.string.download_notif_channel_done),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            sysManager.createNotificationChannel(progressChannel)
            sysManager.createNotificationChannel(doneChannel)
        }
    }

    private fun canPostNotifications(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun notifyDownloadStarted(item: DownloadItem, knownTotalBytes: Long) {
        if (!canPostNotifications()) return
        try {
            val sizeText = if (knownTotalBytes > 0L) {
                UrlUtils.formatBytes(knownTotalBytes)
            } else {
                context.getString(R.string.download_size_unknown)
            }
            val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(context.getString(R.string.download_notif_started))
                .setContentText("${item.fileName} • $sizeText")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(100, 0, knownTotalBytes <= 0L)
                .setContentIntent(createOpenAppDownloadsPendingIntent(item.id.hashCode()))

            notificationManager.notify(notifIdFor(item.id), builder.build())
        } catch (_: Throwable) {
        }
    }

    fun notifyDownloadProgress(item: DownloadItem) {
        if (!canPostNotifications()) return
        try {
            val downloaded = UrlUtils.formatBytes(item.downloadedBytes)
            val detail = if (item.totalBytes > 0L && item.progressPercent >= 0) {
                val total = UrlUtils.formatBytes(item.totalBytes)
                val etaPart = if (item.etaSeconds >= 0L) {
                    " • ${context.getString(R.string.download_eta_remaining, UrlUtils.formatEta(item.etaSeconds))}"
                } else {
                    ""
                }
                "$downloaded / $total (${item.progressPercent}%)$etaPart"
            } else {
                downloaded
            }

            val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(item.fileName)
                .setContentText(detail)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(
                    100,
                    item.progressPercent.coerceIn(0, 100),
                    item.progressPercent < 0,
                )
                .setContentIntent(createOpenAppDownloadsPendingIntent(item.id.hashCode()))

            notificationManager.notify(notifIdFor(item.id), builder.build())
        } catch (_: Throwable) {
        }
    }

    fun notifyDownloadPaused(item: DownloadItem) {
        if (!canPostNotifications()) return
        try {
            val id = notifIdFor(item.id)
            val downloaded = UrlUtils.formatBytes(item.downloadedBytes)
            val detail = if (item.totalBytes > 0L && item.progressPercent >= 0) {
                "$downloaded / ${UrlUtils.formatBytes(item.totalBytes)} (${item.progressPercent}%)"
            } else {
                downloaded
            }
            val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(android.R.drawable.ic_media_pause)
                .setContentTitle(context.getString(R.string.download_notif_paused))
                .setContentText("${item.fileName} • $detail")
                .setOngoing(false)
                .setAutoCancel(true)
                .setProgress(
                    100,
                    item.progressPercent.coerceIn(0, 100),
                    item.progressPercent < 0,
                )
                .setContentIntent(createOpenAppDownloadsPendingIntent(id))

            notificationManager.notify(id, builder.build())
        } catch (_: Throwable) {
        }
    }

    fun notifyDownloadCompleted(item: DownloadItem, openFileIntent: Intent?) {
        if (!canPostNotifications()) return
        try {
            val id = notifIdFor(item.id)
            notificationManager.cancel(id)

            val sizeText = UrlUtils.formatBytes(item.downloadedBytes.coerceAtLeast(item.totalBytes))
            val pendingIntent = if (openFileIntent != null) {
                PendingIntent.getActivity(
                    context,
                    id,
                    openFileIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            } else {
                createOpenAppDownloadsPendingIntent(id)
            }

            val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETED)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(context.getString(R.string.download_notif_completed))
                .setContentText("${item.fileName} • $sizeText")
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)

            notificationManager.notify(id + 1, builder.build())
        } catch (_: Throwable) {
        }
    }

    fun notifyDownloadFailed(item: DownloadItem) {
        if (!canPostNotifications()) return
        try {
            val id = notifIdFor(item.id)
            notificationManager.cancel(id)

            val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETED)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(context.getString(R.string.download_notif_failed))
                .setContentText(item.fileName)
                .setAutoCancel(true)
                .setContentIntent(createOpenAppDownloadsPendingIntent(id))

            notificationManager.notify(id + 1, builder.build())
        } catch (_: Throwable) {
        }
    }

    private fun createOpenAppDownloadsPendingIntent(requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_DOWNLOADS, true)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notifIdFor(itemId: String): Int =
        (itemId.hashCode() and 0x0FFFFFFF).coerceAtLeast(1000)

    companion object {
        const val EXTRA_OPEN_DOWNLOADS = "extra_open_downloads"
        private const val CHANNEL_PROGRESS = "super_browser_dl_progress"
        private const val CHANNEL_COMPLETED = "super_browser_dl_done"
    }
}
