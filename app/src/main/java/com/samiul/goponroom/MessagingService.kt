package com.samiul.goponroom

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** Shows incoming FCM messages as system notifications. */
class MessagingService : FirebaseMessagingService() {

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title ?: message.data["title"] ?: "🔐 গোপনরুম"
        val body = message.notification?.body ?: message.data["body"] ?: "রুমে নতুন মেসেজ এসেছে।"
        showNotification(title, body)
    }

    override fun onNewToken(token: String) {
        getSharedPreferences("goponroom", Context.MODE_PRIVATE)
            .edit().putString("fcm_token", token).apply()
    }

    private fun showNotification(title: String, body: String) {
        val channelId = "goponroom_messages"
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            channelId, "গোপনরুম মেসেজ", NotificationManager.IMPORTANCE_HIGH
        )
        channel.description = "রুমে নতুন মেসেজ এলে জানান দেয়"
        nm.createNotificationChannel(channel)

        val intent = Intent(this, ChatActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // One notification per room/chat: new messages replace the old one
        // and show a count instead of stacking separate notifications.
        val prefs = getSharedPreferences("goponroom", Context.MODE_PRIVATE)
        val countKey = "notif_count_" + body.hashCode()
        val count = prefs.getInt(countKey, 0) + 1
        prefs.edit().putInt(countKey, count).apply()
        val text = if (count > 1) body + " (" + count + "টি নতুন মেসেজ)" else body
        val notification = Notification.Builder(this, channelId)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setNumber(count)
            .build()
        nm.notify(body.hashCode(), notification)
    }
}
