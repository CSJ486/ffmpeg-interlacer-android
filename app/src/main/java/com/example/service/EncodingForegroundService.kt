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
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ffmpeg.FFmpegRuntimeBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object EncodingServiceController {
    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    @Volatile
    var onCancelRequested: (() -> Unit)? = null

    internal fun setRunning(running: Boolean) {
        _isServiceRunning.value = running
    }

    fun start(context: Context, title: String, subtitle: String) {
        val intent = Intent(context, EncodingForegroundService::class.java).apply {
            action = EncodingForegroundService.ACTION_START
            putExtra(EncodingForegroundService.EXTRA_TITLE, title)
            putExtra(EncodingForegroundService.EXTRA_SUBTITLE, subtitle)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun updateProgress(context: Context, title: String, subtitle: String, progressPercent: Int) {
        if (!_isServiceRunning.value) return
        val intent = Intent(context, EncodingForegroundService::class.java).apply {
            action = EncodingForegroundService.ACTION_UPDATE
            putExtra(EncodingForegroundService.EXTRA_TITLE, title)
            putExtra(EncodingForegroundService.EXTRA_SUBTITLE, subtitle)
            putExtra(EncodingForegroundService.EXTRA_PROGRESS, progressPercent.coerceIn(0, 100))
        }
        context.startService(intent)
    }

    fun stop(context: Context) {
        if (!_isServiceRunning.value) return
        val intent = Intent(context, EncodingForegroundService::class.java).apply {
            action = EncodingForegroundService.ACTION_STOP
        }
        context.startService(intent)
    }
}

class EncodingForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "ffmpeg_interlace_encoding_channel"
        const val NOTIFICATION_ID = 48601
        const val ACTION_START = "com.csj486.ffmpeginterlacer.action.START_ENCODE"
        const val ACTION_UPDATE = "com.csj486.ffmpeginterlacer.action.UPDATE_ENCODE"
        const val ACTION_CANCEL = "com.csj486.ffmpeginterlacer.action.CANCEL_ENCODE"
        const val ACTION_STOP = "com.csj486.ffmpeginterlacer.action.STOP_ENCODE"

        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_SUBTITLE = "extra_subtitle"
        const val EXTRA_PROGRESS = "extra_progress"
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.app_name)
                val subtitle = intent.getStringExtra(EXTRA_SUBTITLE) ?: "Preparing FFmpeg pipeline..."
                acquireWakeLock()
                startForegroundCompat(buildNotification(title, subtitle, 0, indeterminate = true))
                EncodingServiceController.setRunning(true)
            }
            ACTION_UPDATE -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.app_name)
                val subtitle = intent.getStringExtra(EXTRA_SUBTITLE) ?: "Encoding..."
                val progress = intent.getIntExtra(EXTRA_PROGRESS, 0)
                val nm = getSystemService(NotificationManager::class.java)
                nm?.notify(NOTIFICATION_ID, buildNotification(title, subtitle, progress, indeterminate = false))
            }
            ACTION_CANCEL -> {
                FFmpegRuntimeBridge.cancelActiveSession()
                EncodingServiceController.onCancelRequested?.invoke()
                stopSelfCleanly()
            }
            ACTION_STOP -> {
                stopSelfCleanly()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ mediaProcessing FGS timeout compliance
        FFmpegRuntimeBridge.cancelActiveSession()
        EncodingServiceController.onCancelRequested?.invoke()
        stopSelfCleanly()
    }

    override fun onDestroy() {
        releaseWakeLock()
        EncodingServiceController.setRunning(false)
        super.onDestroy()
    }

    private fun stopSelfCleanly() {
        releaseWakeLock()
        EncodingServiceController.setRunning(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startForegroundCompat(notification: Notification) {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            }
            else -> {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun buildNotification(
        title: String,
        subtitle: String,
        progress: Int,
        indeterminate: Boolean
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, EncodingForegroundService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPending = PendingIntent.getService(
            this,
            1,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, progress, indeterminate)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPending)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        try {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "FFmpegInterlaceEncoder::EncodingWakeLock"
            )?.apply {
                setReferenceCounted(false)
                // Cap wakelock to 5 hours to stay safely within Android 15 mediaProcessing 6h limit
                acquire(5 * 60 * 60 * 1000L)
            }
        } catch (_: Throwable) {
            // Best effort
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Throwable) {
            // Safe ignore
        } finally {
            wakeLock = null
        }
    }
}
