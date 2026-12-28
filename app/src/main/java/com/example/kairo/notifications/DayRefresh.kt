package com.example.kairo.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.kairo.data.DayMaker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar

/** Makes today's plan and its reminders with Kairo closed: early each morning, and after a restart or update, which clear alarms. */
class DayRefresh : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        arm(app)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (withTimeoutOrNull(8_000) { quietly(app) } != true) whenOnline(app)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val JOB = 1

        /** Sets the next morning's refresh. */
        fun arm(context: Context) {
            context.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, nextMorning(System.currentTimeMillis()),
                PendingIntent.getBroadcast(context, 0, Intent(context, DayRefresh::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            )
        }

        /** 3 am: after a late trip home, before an early start. */
        internal fun nextMorning(now: Long): Long = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 3); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis

        /** False when the plan failed or something in it couldn't be fetched. */
        internal suspend fun quietly(context: Context): Boolean = try {
            DayMaker.refresh(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }

        /** Right after a restart there is often no connection yet. */
        private fun whenOnline(context: Context) {
            context.getSystemService(JobScheduler::class.java)?.schedule(
                JobInfo.Builder(JOB, ComponentName(context, DayRefreshJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build()
            )
        }
    }
}

// shortcut: tries once when online; retry with a limit if feeds turn out to fail often.
class DayRefreshJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.IO).launch {
            DayRefresh.quietly(applicationContext)
            jobFinished(params, false)
        }
        return true
    }

    /** Cut off (connection lost, say): run again later. */
    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }
}
