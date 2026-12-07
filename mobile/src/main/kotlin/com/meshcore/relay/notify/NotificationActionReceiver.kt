package com.meshcore.relay.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.meshcore.relay.ble.MeshCoreBleService
import com.meshcore.relay.data.RelayRepository
import com.meshcore.relay.model.ConversationType

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val convId = intent.getStringExtra(NotificationFilterEngine.EXTRA_CONV_ID) ?: return
        val notifId = intent.getIntExtra(NotificationFilterEngine.EXTRA_NOTIF_ID, 0)

        when (intent.action) {
            NotificationFilterEngine.ACTION_MARK_READ -> {
                RelayRepository.getInstance(context).markConversationRead(convId)
                if (notifId != 0) NotificationManagerCompat.from(context).cancel(notifId)
            }
            NotificationFilterEngine.ACTION_REPLY -> {
                val replyText = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(NotificationFilterEngine.KEY_TEXT_REPLY)
                    ?.toString()
                    ?.trim()
                if (!replyText.isNullOrEmpty()) {
                    val convType = intent.getStringExtra(NotificationFilterEngine.EXTRA_CONV_TYPE)
                        ?: ConversationType.DM.name
                    val svcIntent = Intent(context, MeshCoreBleService::class.java).apply {
                        action = MeshCoreBleService.ACTION_SEND_REPLY
                        putExtra(MeshCoreBleService.EXTRA_CONV_ID, convId)
                        putExtra(MeshCoreBleService.EXTRA_CONV_TYPE, convType)
                        putExtra(MeshCoreBleService.EXTRA_TEXT, replyText)
                    }
                    context.startForegroundService(svcIntent)
                }
                RelayRepository.getInstance(context).markConversationRead(convId)
                if (notifId != 0) NotificationManagerCompat.from(context).cancel(notifId)
            }
        }
    }
}
