package ru.digitalpunk.lumi.updates

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import io.github.rstrlnkv.updater.AndroidApkCache
import io.github.rstrlnkv.updater.Stage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ru.digitalpunk.lumi.LumiApplication
import ru.digitalpunk.lumi.about.Channel

/** The scheduled update check; it never starts Gecko. */
class UpdateJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val running = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as LumiApplication
        running[params.jobId] = scope.launch {
            val resume = params.jobId == AndroidApkCache.RESUME_JOB
            val enabled = app.settings.updatesOn.first() && (!resume || AndroidApkCache.automatic(app))
            val failed = enabled && !app.updates.checkAndNotify()
            val paused = AndroidApkCache.state.value.stage == Stage.WAITING
            if (enabled && !resume && paused) AndroidApkCache.retry(app, UpdateJobService::class.java)
            running.remove(params.jobId)
            jobFinished(params, failed || (enabled && resume && paused))
        }
        return true
    }

    /** The system stopped the job (the network went away): try again later. */
    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

object UpdateSchedule {
    const val JOB_ID = 4201

    /** On: one periodic job, kept across reboots; reschedule when the subscription period changes. Off: no job. */
    fun sync(context: Context, on: Boolean, channel: Channel) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (!on) {
            scheduler.cancel(AndroidApkCache.RESUME_JOB)
            return scheduler.cancel(JOB_ID)
        }
        val interval = channel.feed().intervalMillis()
        if (scheduler.getPendingJob(JOB_ID)?.intervalMillis == interval) return
        scheduler.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, UpdateJobService::class.java))
                .setPeriodic(interval)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build(),
        )
    }
}
