package com.bigshelf.app.data

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bigshelf.app.MainActivity

internal class UploadNotifications(private val context: Context) {
    private val notifier = NotificationManagerCompat.from(context)

    init {
        notifier.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW).setName("Uploads").build(),
        )
    }

    fun builder(title: String) = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_upload)
        .setContentTitle(title)
        .setContentIntent(
            PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            ),
        )

    // Dropped silently by the system when POST_NOTIFICATIONS was refused
    @SuppressLint("MissingPermission")
    fun notify(id: Int, notification: Notification) = notifier.notify(id, notification)

    fun notifyResult(title: String, text: String, id: Int) =
        notify(id, builder(title).setContentText(text).setAutoCancel(true).build())

    fun cancelProgress(id: Int) = notifier.cancel(id)

    companion object {
        private const val CHANNEL = "backup"
    }
}
