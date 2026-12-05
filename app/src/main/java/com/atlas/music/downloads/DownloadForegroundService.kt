package com.atlas.music.downloads

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.atlas.music.AtlasApplication
import com.atlas.music.MainActivity
import com.atlas.music.R
import com.atlas.music.data.db.DownloadStatus
import com.atlas.music.data.db.DownloadTaskEntity
import com.atlas.music.di.ServiceLocator
import com.atlas.music.util.DownloadStateMachine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Parallel download worker foreground service. Lives as a foreground service so
 * concurrent downloads survive the UI being closed. Never used for anything else.
 */
class DownloadForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeTasks = ConcurrentHashMap<Long, DownloadTaskEntity>()
    private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1)
                if (taskId != -1L) scope.launch { ServiceLocator.downloadManager.cancel(taskId) }
                return START_NOT_STICKY
            }
            else -> startProcessing()
        }
        return START_NOT_STICKY
    }

    private fun startProcessing() {
        if (running) return
        running = true
        startForeground(NOTIFICATION_ID, buildNotification(null))
        scope.launch {
            try {
                ServiceLocator.downloadManager.processQueue { task ->
                    updateNotification(task)
                }
            } finally {
                running = false
                activeTasks.clear()
                // Queue drained — stop cleanly, leaving the last result visible in Downloads.
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun updateNotification(task: DownloadTaskEntity) {
        if (DownloadStateMachine.isTerminal(task.status)) {
            activeTasks.remove(task.id)
        } else {
            activeTasks[task.id] = task
        }
        val notification = buildNotification(task)
        val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(latestTask: DownloadTaskEntity?): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val inFlight = activeTasks.values.filter {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.FETCHING_INFO
        }
        val title: String
        val subtitle: String?
        val progress: Int
        val indeterminate: Boolean
        val ongoing: Boolean

        when {
            inFlight.size > 1 -> {
                val downloading = inFlight.filter { it.status == DownloadStatus.DOWNLOADING }
                val avgProgress = if (downloading.isNotEmpty()) {
                    downloading.map { it.progress.coerceIn(0f, 1f) }.average().toFloat()
                } else 0f
                progress = (avgProgress * 100).toInt()
                title = "Downloading ${inFlight.size} tracks · $progress%"
                val first = (downloading.firstOrNull() ?: inFlight.first()).title.take(36)
                subtitle = "$first + ${inFlight.size - 1} more"
                indeterminate = downloading.isEmpty()
                ongoing = true
            }
            inFlight.size == 1 -> {
                val t = inFlight.first()
                title = if (t.status == DownloadStatus.FETCHING_INFO) "Reading “${t.title.take(50)}”…" else "Downloading “${t.title.take(55)}”"
                subtitle = null
                progress = if (t.status == DownloadStatus.DOWNLOADING) (t.progress * 100).toInt() else 0
                indeterminate = t.status == DownloadStatus.FETCHING_INFO
                ongoing = true
            }
            latestTask == null -> {
                title = "Downloads"
                subtitle = null
                progress = 0
                indeterminate = false
                ongoing = false
            }
            latestTask.status == DownloadStatus.COMPLETED -> {
                title = "Saved “${latestTask.title.take(60)}”"
                subtitle = null
                progress = 100
                indeterminate = false
                ongoing = false
            }
            latestTask.status == DownloadStatus.FAILED -> {
                title = "Download failed"
                subtitle = latestTask.error?.take(60)
                progress = 0
                indeterminate = false
                ongoing = false
            }
            latestTask.status == DownloadStatus.CANCELLED -> {
                title = "Download cancelled"
                subtitle = null
                progress = 0
                indeterminate = false
                ongoing = false
            }
            else -> {
                title = "Queued “${latestTask.title.take(60)}”"
                subtitle = null
                progress = 0
                indeterminate = false
                ongoing = true
            }
        }

        return NotificationCompat.Builder(this, AtlasApplication.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .apply { if (!subtitle.isNullOrBlank()) setContentText(subtitle) }
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .setContentIntent(open)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_CANCEL = "com.atlas.music.downloads.CANCEL"
        const val EXTRA_TASK_ID = "task_id"
        private const val NOTIFICATION_ID = 7001

        fun start(context: Context) {
            val intent = Intent(context, DownloadForegroundService::class.java)
            context.startForegroundService(intent)
        }

        fun cancel(context: Context, taskId: Long) {
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_TASK_ID, taskId)
            }
            context.startService(intent)
        }
    }
}
