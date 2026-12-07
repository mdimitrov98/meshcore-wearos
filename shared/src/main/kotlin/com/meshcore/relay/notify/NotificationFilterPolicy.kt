package com.meshcore.relay.notify

import com.meshcore.relay.model.ConversationType
import com.meshcore.relay.model.MeshMessage
import com.meshcore.relay.model.NotificationFilterConfig

data class FilterResult(
    val notifyPhone: Boolean,
    val notifyWatch: Boolean,
    val reason: String
)

object NotificationFilterPolicy {

    fun evaluate(
        message: MeshMessage,
        config: NotificationFilterConfig,
        nowMs: Long,
        lastNotifiedByConvMs: MutableMap<String, Long>
    ): FilterResult {
        if (message.isOutgoing) {
            return FilterResult(notifyPhone = false, notifyWatch = false, reason = "outgoing")
        }
        if (config.muteAll) {
            return FilterResult(notifyPhone = false, notifyWatch = false, reason = "mute_all")
        }

        if (message.isMention) {
            if (config.muteMentions) {
                return FilterResult(notifyPhone = false, notifyWatch = false, reason = "mute_mentions")
            }
            return FilterResult(
                notifyPhone = !config.watchOnlyMode,
                notifyWatch = true,
                reason = "mention_priority"
            )
        }

        if (message.conversationId in config.mutedConversationIds) {
            return FilterResult(notifyPhone = false, notifyWatch = false, reason = "muted_conversation")
        }

        val typeMuted = when (message.conversationType) {
            ConversationType.DM -> config.muteDms
            ConversationType.ROOM -> config.muteRooms
            ConversationType.CHANNEL -> config.muteChannels
        }
        if (typeMuted) {
            return FilterResult(notifyPhone = false, notifyWatch = false, reason = "muted_type")
        }

        if (config.cooldownSeconds > 0) {
            val prev = lastNotifiedByConvMs[message.conversationId] ?: 0L
            if (nowMs - prev < config.cooldownSeconds * 1000L) {
                return FilterResult(notifyPhone = false, notifyWatch = false, reason = "cooldown")
            }
            lastNotifiedByConvMs[message.conversationId] = nowMs
        }

        return FilterResult(
            notifyPhone = !config.watchOnlyMode,
            notifyWatch = true,
            reason = "allowed"
        )
    }
}
