package com.meshcore.relay.notify

import com.meshcore.relay.model.ConversationType
import com.meshcore.relay.model.MeshMessage
import com.meshcore.relay.model.NotificationFilterConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationFilterPolicyTest {

    private fun msg(
        type: ConversationType = ConversationType.CHANNEL,
        convId: String = "ch:0",
        isMention: Boolean = false,
        isOutgoing: Boolean = false
    ) = MeshMessage(
        id = "1",
        conversationId = convId,
        conversationTitle = "Public",
        conversationType = type,
        senderName = "Alice",
        text = "Hi",
        timestampSec = 1000L,
        isMention = isMention,
        isOutgoing = isOutgoing
    )

    @Test
    fun `muteAll blocks everything including mentions`() {
        val cfg = NotificationFilterConfig(muteAll = true)
        val res = NotificationFilterPolicy.evaluate(msg(isMention = true), cfg, 10_000L, mutableMapOf())
        assertFalse(res.notifyPhone)
        assertFalse(res.notifyWatch)
    }

    @Test
    fun `mention overrides muted channel unless muteMentions is enabled`() {
        val cfg = NotificationFilterConfig(muteChannels = true, muteMentions = false)
        val res = NotificationFilterPolicy.evaluate(msg(isMention = true), cfg, 10_000L, mutableMapOf())
        assertTrue(res.notifyPhone)
        assertTrue(res.notifyWatch)
        assertEquals("mention_priority", res.reason)
    }

    @Test
    fun `watchOnlyMode silences phone while keeping watch alerts`() {
        val cfg = NotificationFilterConfig(watchOnlyMode = true)
        val res = NotificationFilterPolicy.evaluate(msg(type = ConversationType.DM), cfg, 10_000L, mutableMapOf())
        assertFalse(res.notifyPhone)
        assertTrue(res.notifyWatch)
    }

    @Test
    fun `cooldown throttles rapid messages in same conversation`() {
        val cfg = NotificationFilterConfig(cooldownSeconds = 60)
        val map = mutableMapOf<String, Long>()
        val r1 = NotificationFilterPolicy.evaluate(msg(), cfg, 100_000L, map)
        val r2 = NotificationFilterPolicy.evaluate(msg(), cfg, 120_000L, map)
        val r3 = NotificationFilterPolicy.evaluate(msg(), cfg, 170_000L, map)
        assertTrue(r1.notifyWatch)
        assertFalse(r2.notifyWatch)
        assertTrue(r3.notifyWatch)
    }
}
