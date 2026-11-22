package com.gahmed.reellimit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

object Notifier {

    private const val CHANNEL_STATUS = "status"
    private const val CHANNEL_PROBLEMS = "problems"

    const val ID_STATUS = 1
    private const val ID_PROBLEM = 2

    fun manager(context: Context): NotificationManager = context.systemService<NotificationManager>()

    fun ensureChannels(context: Context) {
        val nm = manager(context)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_STATUS, "Time left", NotificationManager.IMPORTANCE_LOW).apply {
                description = "The small permanent notification with today's time left"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PROBLEMS, "Problems", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Tells you if the blocker has stopped working"
            }
        )
    }

    fun notificationsAllowed(context: Context): Boolean {
        val nm = manager(context)
        if (!nm.areNotificationsEnabled()) return false
        val channel = nm.getNotificationChannel(CHANNEL_PROBLEMS)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun status(context: Context): Notification {
        val report = Health.report(context)
        return Notification.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setColor(context.getColor(if (report.level == Health.Level.BAD) R.color.problem else R.color.brand))
            .setContentTitle(report.title)
            .setContentText(report.text)
            .setStyle(Notification.BigTextStyle().bigText(report.text))
            .setShowWhen(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent(context))
            .build()
    }

    /** One notification at a time; repeating the same problem doesn't beep again. */
    fun postProblem(context: Context, title: String, text: String) {
        val notification = Notification.Builder(context, CHANNEL_PROBLEMS)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setColor(context.getColor(R.color.problem))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_ERROR)
            .setContentIntent(openAppIntent(context))
            .build()
        manager(context).notify(ID_PROBLEM, notification)
    }

    fun clearProblem(context: Context) = manager(context).cancel(ID_PROBLEM)

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context, 10, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
