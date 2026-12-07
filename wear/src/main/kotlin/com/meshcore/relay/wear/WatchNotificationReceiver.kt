package com.meshcore.relay.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.meshcore.relay.model.ConversationType

class WatchNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val convId = intent.getStringExtra(WatchDataLayerService.EXTRA_CONV_ID) ?: return
        val notifId = intent.getIntExtra(WatchDataLayerService.EXTRA_NOTIF_ID, 0)
        val repo = WatchRepository.getInstance(context)

        when (intent.action) {
            WatchDataLayerService.ACTION_WATCH_MARK_READ -> {
                repo.markConversationRead(convId)
                if (notifId != 0) NotificationManagerCompat.from(context).cancel(notifId)
            }
            WatchDataLayerService.ACTION_WATCH_REPLY -> {
                val reply = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(WatchDataLayerService.KEY_WATCH_REPLY)
                    ?.toString()
                    ?.trim()
                if (!reply.isNullOrEmpty()) {
                    val convType = intent.getStringExtra(WatchDataLayerService.EXTRA_CONV_TYPE)
                    if (convType == ConversationType.CHANNEL.name || convId.startsWith("ch:")) {
                        val idx = convId.removePrefix("ch:").toIntOrNull() ?: 0
                        repo.sendChannelMessage(idx, reply)
                    } else {
                        val prefix = convId.removePrefix("dm:")
                        val contact = repo.snapshot.value.contacts.firstOrNull {
                            it.publicKeyHex.startsWith(prefix, ignoreCase = true)
                        }
                        repo.sendDirectMessage(contact?.publicKeyHex ?: prefix, reply)
                    }
                    repo.markConversationRead(convId)
                }
                if (notifId != 0) NotificationManagerCompat.from(context).cancel(notifId)
            }
        }
    }
}
