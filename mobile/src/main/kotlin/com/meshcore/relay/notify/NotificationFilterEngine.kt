package com.meshcore.relay.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import com.meshcore.relay.R
import com.meshcore.relay.model.ConversationType
import com.meshcore.relay.model.MeshMessage
import com.meshcore.relay.model.NotificationFilterConfig
import com.meshcore.relay.ui.MainActivity
import java.util.concurrent.ConcurrentHashMap

class NotificationFilterEngine(private val context: Context) {

    private val lastNotifiedByConversation = ConcurrentHashMap<String, Long>()

    companion object {
        const val CHANNEL_RELAY_SERVICE = "meshcore_relay_service"
        const val CHANNEL_MESSAGES = "meshcore_messages"
        const val CHANNEL_MENTIONS = "meshcore_mentions"
        const val CHANNEL_ALERTS = "meshcore_alerts"

        const val KEY_TEXT_REPLY = "key_meshcore_reply"
        const val ACTION_REPLY = "com.meshcore.relay.ACTION_REPLY"
        const val ACTION_MARK_READ = "com.meshcore.relay.ACTION_MARK_READ"
        const val EXTRA_CONV_ID = "extra_conv_id"
        const val EXTRA_CONV_TYPE = "extra_conv_type"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }

    fun ensureChannels() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val serviceChannel = NotificationChannel(
            CHANNEL_RELAY_SERVICE,
            "MeshCore Relay Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps MeshCore radio connected in the background"
            setShowBadge(false)
        }
        val msgChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            "Mesh Messages",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Incoming MeshCore direct messages, rooms, and channels"
        }
        val mentionChannel = NotificationChannel(
            CHANNEL_MENTIONS,
            "Mentions & Keywords",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Direct mentions and custom keyword alerts"
        }
        val alertChannel = NotificationChannel(
            CHANNEL_ALERTS,
            "Radio & Repeater Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "BLE disconnect and low-battery warnings"
        }
        manager.createNotificationChannels(
            listOf(serviceChannel, msgChannel, mentionChannel, alertChannel)
        )
    }

    fun evaluate(message: MeshMessage, config: NotificationFilterConfig): FilterResult =
        NotificationFilterPolicy.evaluate(
            message = message,
            config = config,
            nowMs = System.currentTimeMillis(),
            lastNotifiedByConvMs = lastNotifiedByConversation
        )

    fun postPhoneMessageNotification(message: MeshMessage) {
        if (ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        ensureChannels()
        val notifId = message.conversationId.hashCode() and 0x7FFFFFFF
        val channelId = if (message.isMention) CHANNEL_MENTIONS else CHANNEL_MESSAGES

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(EXTRA_CONV_ID, message.conversationId)
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
            .setLabel("Reply on MeshCore")
            .build()

        val replyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_REPLY
            putExtra(EXTRA_CONV_ID, message.conversationId)
            putExtra(EXTRA_CONV_TYPE, message.conversationType.name)
            putExtra(EXTRA_NOTIF_ID, notifId)
        }
        val replyPending = PendingIntent.getBroadcast(
            context,
            notifId + 10_000,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        val readIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_MARK_READ
            putExtra(EXTRA_CONV_ID, message.conversationId)
            putExtra(EXTRA_NOTIF_ID, notifId)
        }
        val readPending = PendingIntent.getBroadcast(
            context,
            notifId + 20_000,
            readIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val senderPerson = Person.Builder()
            .setName(message.senderName)
            .build()

        val style = NotificationCompat.MessagingStyle(Person.Builder().setName("Me").build())
            .setConversationTitle(
                if (message.conversationType == ConversationType.DM) null else message.conversationTitle
            )
            .addMessage(message.text, message.timestampSec * 1000L, senderPerson)

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setStyle(style)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .setLocalOnly(true) // Watch gets its own dedicated Wear OS Data Layer notification & UI
            .addAction(
                NotificationCompat.Action.Builder(
                    R.drawable.ic_launcher_fg,
                    "Reply",
                    replyPending
                ).addRemoteInput(remoteInput).build()
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    R.drawable.ic_launcher_fg,
                    "Mark Read",
                    readPending
                ).build()
            )
            .build()

        NotificationManagerCompat.from(context).notify(notifId, notification)
    }

    fun postPhoneAlert(title: String, body: String, id: Int = 9001) {
        if (ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannels()
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle(title)
            .setContentText(body)
            .setLocalOnly(true)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}
