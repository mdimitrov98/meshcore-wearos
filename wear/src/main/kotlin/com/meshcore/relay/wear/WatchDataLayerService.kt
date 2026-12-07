package com.meshcore.relay.wear

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.meshcore.relay.R
import com.meshcore.relay.datalayer.DataLayerPaths
import com.meshcore.relay.model.MeshMessage
import kotlinx.serialization.json.Json

class WatchDataLayerService : WearableListenerService() {

    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        const val CHANNEL_WATCH_MSG = "meshcore_watch_msg"
        const val CHANNEL_WATCH_ALERT = "meshcore_watch_alert"
        const val KEY_WATCH_REPLY = "key_watch_reply"
        const val ACTION_WATCH_REPLY = "com.meshcore.relay.wear.ACTION_REPLY"
        const val ACTION_WATCH_MARK_READ = "com.meshcore.relay.wear.ACTION_MARK_READ"
        const val EXTRA_CONV_ID = "extra_conv_id"
        const val EXTRA_CONV_TYPE = "extra_conv_type"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val repo = WatchRepository.getInstance(applicationContext)
        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            val map = DataMapItem.fromDataItem(event.dataItem).dataMap
            when (event.dataItem.uri.path) {
                DataLayerPaths.DATA_SNAPSHOT -> {
                    val gz = map.getByteArray(DataLayerPaths.KEY_PAYLOAD_GZ)
                    if (gz != null) {
                        repo.updateFromCompressedBytes(gz)
                    } else {
                        val payload = map.getString(DataLayerPaths.KEY_PAYLOAD_JSON)
                        if (!payload.isNullOrBlank()) repo.updateFromJson(payload)
                    }
                }
                DataLayerPaths.DATA_FILTERS -> {
                    val payload = map.getString(DataLayerPaths.KEY_PAYLOAD_JSON)
                    if (!payload.isNullOrBlank()) repo.updateFiltersFromJson(payload)
                }
            }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val repo = WatchRepository.getInstance(applicationContext)
        when (messageEvent.path) {
            DataLayerPaths.EVENT_SNAPSHOT_SYNC -> {
                repo.updateFromCompressedBytes(messageEvent.data)
            }
            DataLayerPaths.EVENT_FILTERS_SYNC -> {
                repo.updateFiltersFromJson(String(messageEvent.data, Charsets.UTF_8))
            }
            DataLayerPaths.EVENT_NEW_MESSAGE -> {
                val raw = String(messageEvent.data, Charsets.UTF_8)
                val msg = runCatching { json.decodeFromString<MeshMessage>(raw) }.getOrNull() ?: return
                postWatchMessageNotification(msg)
            }
            DataLayerPaths.EVENT_CONNECTION_ALERT -> {
                val raw = String(messageEvent.data, Charsets.UTF_8)
                val lines = raw.split("\n", limit = 2)
                postWatchAlert(lines.getOrElse(0) { "MeshCore" }, lines.getOrElse(1) { "" })
            }
        }
    }

    private fun ensureChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_WATCH_MSG, "MeshCore Messages", NotificationManager.IMPORTANCE_HIGH)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_WATCH_ALERT, "MeshCore Alerts", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun postWatchMessageNotification(msg: MeshMessage) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        ensureChannels()
        val notifId = msg.conversationId.hashCode() and 0x7FFFFFFF

        val openPending = PendingIntent.getActivity(
            this,
            notifId,
            Intent(this, WatchMainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(EXTRA_CONV_ID, msg.conversationId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val quickReplies = WatchRepository.getInstance(this).snapshot.value.filters.quickReplies
        val remoteInput = RemoteInput.Builder(KEY_WATCH_REPLY)
            .setLabel("Reply")
            .setChoices(quickReplies.toTypedArray())
            .build()

        val replyPending = PendingIntent.getBroadcast(
            this,
            notifId + 1000,
            Intent(this, WatchNotificationReceiver::class.java).apply {
                action = ACTION_WATCH_REPLY
                putExtra(EXTRA_CONV_ID, msg.conversationId)
                putExtra(EXTRA_CONV_TYPE, msg.conversationType.name)
                putExtra(EXTRA_NOTIF_ID, notifId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        val readPending = PendingIntent.getBroadcast(
            this,
            notifId + 2000,
            Intent(this, WatchNotificationReceiver::class.java).apply {
                action = ACTION_WATCH_MARK_READ
                putExtra(EXTRA_CONV_ID, msg.conversationId)
                putExtra(EXTRA_NOTIF_ID, notifId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (msg.conversationTitle == msg.senderName) msg.senderName else "${msg.senderName} · ${msg.conversationTitle}"
        val notif = NotificationCompat.Builder(this, CHANNEL_WATCH_MSG)
            .setSmallIcon(R.drawable.ic_complication_mesh)
            .setContentTitle(title)
            .setContentText(msg.text)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_complication_mesh, "Reply", replyPending)
                    .addRemoteInput(remoteInput)
                    .build()
            )
            .addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_complication_mesh, "Read", readPending).build()
            )
            .build()

        NotificationManagerCompat.from(this).notify(notifId, notif)
    }

    private fun postWatchAlert(title: String, body: String) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        ensureChannels()
        val notif = NotificationCompat.Builder(this, CHANNEL_WATCH_ALERT)
            .setSmallIcon(R.drawable.ic_complication_mesh)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(this).notify(8801, notif)
    }
}
