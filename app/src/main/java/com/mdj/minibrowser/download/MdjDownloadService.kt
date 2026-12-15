package com.mdj.minibrowser.download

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
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.mdj.minibrowser.MainActivity
import com.mdj.minibrowser.domain.DownloadTransferState
import com.mdj.minibrowser.domain.DownloadTransferStatus
import com.mdj.minibrowser.widget.MdjBrowserWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class MdjDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels(this)
        observeTransfers()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannels(this)
        val coordinator = MdjDownloadCoordinator.getInstance(applicationContext)
        val activeTransfers = coordinator.transfers.value.filter { it.status.isRecoveringOrActive }
        if (activeTransfers.isEmpty()) {
            val fallback = buildSummaryNotification(this, emptyList())
            promoteForeground(fallback)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            runCatching {
                NotificationManagerCompat.from(this).cancel(FOREGROUND_NOTIFICATION_ID)
            }
            stopSelf(startId)
            return START_NOT_STICKY
        }
        promoteForeground(buildSummaryNotification(this, activeTransfers))
        return START_NOT_STICKY
    }

    private fun observeTransfers() {
        val coordinator = MdjDownloadCoordinator.getInstance(applicationContext)
        serviceScope.launch {
            coordinator.transfers.collectLatest { allTransfers ->
                val activeTransfers = allTransfers.filter { it.status.isRecoveringOrActive }
                if (activeTransfers.isEmpty()) {
                    ServiceCompat.stopForeground(
                        this@MdjDownloadService,
                        ServiceCompat.STOP_FOREGROUND_REMOVE
                    )
                    runCatching {
                        NotificationManagerCompat.from(this@MdjDownloadService)
                            .cancel(FOREGROUND_NOTIFICATION_ID)
                    }
                    stopSelf()
                } else {
                    val notification = buildSummaryNotification(this@MdjDownloadService, activeTransfers)
                    if (canPostNotifications(this@MdjDownloadService) &&
                        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            ContextCompat.checkSelfPermission(
                                this@MdjDownloadService,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED)
                    ) {
                        try {
                            NotificationManagerCompat.from(this@MdjDownloadService)
                                .notify(FOREGROUND_NOTIFICATION_ID, notification)
                        } catch (_: SecurityException) {
                            // Notification permission revoked while service was active
                        }
                    }
                }
            }
        }
    }

    private fun promoteForeground(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    FOREGROUND_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(FOREGROUND_NOTIFICATION_ID, notification)
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_PROGRESS = "mdj_downloads_progress"
        const val CHANNEL_ALERTS = "mdj_downloads_alerts"
        const val TERMINAL_NOTIFICATION_TIMEOUT_MS = 3_000L
        private const val FOREGROUND_NOTIFICATION_ID = 4201
        private const val TERMINAL_NOTIFICATION_BASE_ID = 4300
        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
        private val pendingAutoDismissRunnables = ConcurrentHashMap<Int, Runnable>()

        fun ensureNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val progressChannel = NotificationChannel(
                CHANNEL_PROGRESS,
                "Active Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress and retry status for active MDJ downloads"
                setShowBadge(false)
            }
            val alertChannel = NotificationChannel(
                CHANNEL_ALERTS,
                "Download Status Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifies when downloads finish or require attention"
            }
            manager.createNotificationChannel(progressChannel)
            manager.createNotificationChannel(alertChannel)
        }

        fun canPostNotifications(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
        }

        fun syncForegroundService(context: Context, transfers: List<DownloadTransferState>) {
            ensureNotificationChannels(context)
            val hasRecoveringOrActive = transfers.any { it.status.isRecoveringOrActive }
            if (hasRecoveringOrActive) {
                val intent = Intent(context, MdjDownloadService::class.java)
                runCatching {
                    ContextCompat.startForegroundService(context, intent)
                }
            }
        }

        fun postTerminalNotification(context: Context, transfer: DownloadTransferState) {
            ensureNotificationChannels(context)
            if (!canPostNotifications(context)) return

            val openIntent = Intent(context, MainActivity::class.java).apply {
                action = MdjBrowserWidgetProvider.ACTION_WIDGET_DOWNLOADS
                putExtra(
                    MdjBrowserWidgetProvider.EXTRA_WIDGET_ACTION,
                    MdjBrowserWidgetProvider.ACTION_WIDGET_DOWNLOADS
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                transfer.id.hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = when (transfer.status) {
                DownloadTransferStatus.COMPLETED -> {
                    NotificationCompat.Builder(context, CHANNEL_ALERTS)
                        .setSmallIcon(android.R.drawable.stat_sys_download_done)
                        .setContentTitle(transfer.fileName)
                        .setContentText("Download complete • ${transfer.destinationLabel}")
                        .setAutoCancel(true)
                        .setTimeoutAfter(TERMINAL_NOTIFICATION_TIMEOUT_MS)
                        .setContentIntent(pendingIntent)
                }
                DownloadTransferStatus.FAILED -> {
                    val failureText = transfer.errorMessage
                        ?.takeIf { it.isNotBlank() }
                        ?: DownloadRecoveryPolicy.FAILURE_AFTER_RETRIES_MESSAGE
                    NotificationCompat.Builder(context, CHANNEL_ALERTS)
                        .setSmallIcon(android.R.drawable.stat_notify_error)
                        .setContentTitle(transfer.fileName)
                        .setContentText(failureText)
                        .setStyle(NotificationCompat.BigTextStyle().bigText(failureText))
                        .setAutoCancel(true)
                        .setTimeoutAfter(TERMINAL_NOTIFICATION_TIMEOUT_MS)
                        .setContentIntent(pendingIntent)
                }
                else -> return
            }

            try {
                val appCtx = context.applicationContext ?: context
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(
                        appCtx,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    val notifId = TERMINAL_NOTIFICATION_BASE_ID +
                        (transfer.id.hashCode() and 0x0FFF)
                    NotificationManagerCompat.from(appCtx).notify(notifId, builder.build())
                    scheduleNotificationAutoDismiss(appCtx, notifId)
                }
            } catch (_: SecurityException) {
                // Notification permission denied or revoked
            }
        }

        private fun scheduleNotificationAutoDismiss(context: Context, notifId: Int) {
            pendingAutoDismissRunnables.remove(notifId)?.let { existing ->
                mainHandler.removeCallbacks(existing)
            }
            val dismissRunnable = object : Runnable {
                override fun run() {
                    pendingAutoDismissRunnables.remove(notifId, this)
                    runCatching {
                        NotificationManagerCompat.from(context).cancel(notifId)
                    }
                }
            }
            pendingAutoDismissRunnables[notifId] = dismissRunnable
            mainHandler.postDelayed(dismissRunnable, TERMINAL_NOTIFICATION_TIMEOUT_MS)
        }

        private fun buildSummaryNotification(
            context: Context,
            activeTransfers: List<DownloadTransferState>
        ): Notification {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                action = MdjBrowserWidgetProvider.ACTION_WIDGET_DOWNLOADS
                putExtra(
                    MdjBrowserWidgetProvider.EXTRA_WIDGET_ACTION,
                    MdjBrowserWidgetProvider.ACTION_WIDGET_DOWNLOADS
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                FOREGROUND_NOTIFICATION_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val primary = activeTransfers.firstOrNull()
            val extraCount = (activeTransfers.size - 1).coerceAtLeast(0)
            val suffix = if (extraCount > 0) " (+$extraCount more)" else ""

            val title = when (primary?.status) {
                DownloadTransferStatus.WAITING_FOR_CONNECTION -> "Waiting for connection$suffix"
                DownloadTransferStatus.RETRYING ->
                    "Retrying (${primary.retryAttempt}/${primary.maxRetryAttempts})$suffix"
                DownloadTransferStatus.IN_PROGRESS -> "Downloading ${primary.fileName}$suffix"
                else -> "MDJ Download Manager"
            }
            val text = when (primary?.status) {
                DownloadTransferStatus.WAITING_FOR_CONNECTION ->
                    "${primary.fileName} will resume automatically when online"
                DownloadTransferStatus.RETRYING ->
                    "${primary.fileName} • Resuming download"
                DownloadTransferStatus.IN_PROGRESS -> {
                    val pct = primary.progressFraction?.let { " • ${(it * 100).toInt()}%" }.orEmpty()
                    "${primary.destinationLabel}$pct"
                }
                else -> "Managing downloads"
            }

            val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pendingIntent)

            if (primary?.status == DownloadTransferStatus.IN_PROGRESS) {
                val frac = primary.progressFraction
                if (frac != null) {
                    builder.setProgress(100, (frac * 100).toInt().coerceIn(0, 100), false)
                } else {
                    builder.setProgress(0, 0, true)
                }
            }
            return builder.build()
        }
    }
}
