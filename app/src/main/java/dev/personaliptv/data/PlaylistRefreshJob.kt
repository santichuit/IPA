package dev.personaliptv.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.atomic.AtomicBoolean

class PlaylistRefreshJob : JobService() {
    private var running: AtomicBoolean? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onStartJob(params: JobParameters): Boolean {
        val stopped = AtomicBoolean(false)
        running = stopped
        val app = applicationContext
        Thread({
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                PlaylistCatalog.dailyRefresh(app, stopped::get)
            } finally {
                main.post {
                    if (running === stopped) {
                        running = null
                        jobFinished(params, false)
                        schedule(app, replace = true)
                    }
                }
            }
        }, "daily-playlist-refresh").start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running?.set(true)
        running = null
        return true
    }

    companion object {
        private const val JOB_ID = 1720

        fun schedule(context: Context, replace: Boolean = false) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            val prefs = PlaylistCatalog.preferences(context)
            if (!PlaylistCatalog.isRemote(PlaylistCatalog.savedSource(prefs))) {
                scheduler.cancel(JOB_ID)
                return
            }
            if (!replace && scheduler.getPendingJob(JOB_ID) != null) return
            val delay = PlaylistCatalog.remainingDelayMs(prefs)
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, PlaylistRefreshJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .apply { if (delay > 0) setMinimumLatency(delay) }
                .build()
            scheduler.schedule(job)
        }
    }
}
