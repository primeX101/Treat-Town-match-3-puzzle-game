package com.adityamathur.treattown.notifications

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
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.adityamathur.treattown.MainActivity
import com.adityamathur.treattown.R
import com.adityamathur.treattown.core.data.DailyGift
import com.adityamathur.treattown.core.data.Lives
import com.adityamathur.treattown.core.data.PlayerRepository
import com.adityamathur.treattown.core.data.ReminderType
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/** Plans and posts local reminders (lives full, daily gift ready, event ending). */
object ReminderScheduler {
    private const val WORK_NAME = "treat_town_reminder"
    const val CHANNEL_ID = "reminders"
    const val EXTRA_TYPE = "notification_type"
    private const val NOTIFICATION_ID = 1001

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = context.getString(R.string.notif_channel_description) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** (Re)plans the next reminder. Called when the app goes to the background. */
    suspend fun schedule(context: Context) {
        val repo = repository(context)
        val reminder = repo.nextReminder(repo.current())
        val wm = WorkManager.getInstance(context)
        if (reminder == null) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val delay = (reminder.atMs - System.currentTimeMillis()).coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
        wm.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    internal fun repository(context: Context): PlayerRepository =
        EntryPointAccessors.fromApplication(context.applicationContext, ReminderEntryPoint::class.java).playerRepository()

    internal fun post(context: Context, type: ReminderType) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val (title, text) = when (type) {
            ReminderType.LIVES_FULL -> R.string.notif_lives_title to R.string.notif_lives_text
            ReminderType.DAILY_GIFT -> R.string.notif_gift_title to R.string.notif_gift_text
            ReminderType.EVENT_ENDING -> R.string.notif_event_title to R.string.notif_event_text
        }
        val open = PendingIntent.getActivity(
            context, type.ordinal,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_TYPE, type.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_treat)
            .setContentTitle(context.getString(title))
            .setContentText(context.getString(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }
}

/** Wakes at the planned time, re-checks the reminder still applies, posts it, plans the next. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = ReminderScheduler.repository(applicationContext)
        val p = repo.current()
        val reminder = repo.nextReminder(p)
        val now = System.currentTimeMillis()
        if (reminder != null && reminder.atMs <= now + DUE_WINDOW_MS && repo.mayNotifyNow(p)) {
            val stillTrue = when (reminder.type) {
                ReminderType.LIVES_FULL -> repo.livesStatus(p).lives >= Lives.MAX
                ReminderType.DAILY_GIFT -> DailyGift.canClaim(p, repo.today())
                ReminderType.EVENT_ENDING -> repo.activeEvent(p) != null
            }
            if (stillTrue) {
                ReminderScheduler.post(applicationContext, reminder.type)
                repo.markNotified()
            }
        }
        ReminderScheduler.schedule(applicationContext)
        return Result.success()
    }

    private companion object {
        const val DUE_WINDOW_MS = 5 * 60_000L
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderEntryPoint {
    fun playerRepository(): PlayerRepository
}
