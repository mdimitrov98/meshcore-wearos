package com.meshcore.relay.datalayer

import com.meshcore.relay.model.ConversationType
import com.meshcore.relay.model.DeviceStatus
import com.meshcore.relay.model.MeshChannel
import com.meshcore.relay.model.MeshContact
import com.meshcore.relay.model.MeshMessage
import com.meshcore.relay.model.NodeType
import com.meshcore.relay.model.NotificationFilterConfig
import com.meshcore.relay.model.RelaySnapshot
import com.meshcore.relay.model.RepeaterState
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DataCompressionTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `gzip round-trips large RelaySnapshot cleanly and compresses well`() {
        val contacts = (1..150).map { i ->
            MeshContact(
                publicKeyHex = "%064x".format(i),
                prefixHex = "%012x".format(i),
                nodeType = if (i % 5 == 0) NodeType.REPEATER else NodeType.CHAT,
                name = "MeshNode_$i"
            )
        }
        val messages = (1..80).map { i ->
            MeshMessage(
                id = "msg_$i",
                conversationId = if (i % 2 == 0) "ch:0" else "dm:000000000001",
                conversationTitle = if (i % 2 == 0) "Public" else "MeshNode_1",
                conversationType = if (i % 2 == 0) ConversationType.CHANNEL else ConversationType.DM,
                senderName = "Sender_$i",
                text = "Test message payload #$i over LoRa mesh radio",
                timestampSec = 1700000000L + i
            )
        }
        val repeaters = (1..20).map { i ->
            RepeaterState(publicKeyHex = "%064x".format(i * 5), name = "Repeater_$i", isLoggedIn = true)
        }
        val snapshot = RelaySnapshot(
            device = DeviceStatus(bleConnected = true, deviceName = "Station", hasBattery = false),
            contacts = contacts,
            channels = listOf(MeshChannel(0, "Public", true)),
            messages = messages,
            repeaters = repeaters,
            filters = NotificationFilterConfig(muteChannels = true, updatedAtMs = 123456L),
            unreadCount = 40
        )

        val rawJson = json.encodeToString(snapshot)
        val compressed = DataCompression.gzip(rawJson)
        val restored = json.decodeFromString<RelaySnapshot>(DataCompression.gunzip(compressed))

        assertTrue("Expected significant compression, raw=${rawJson.length}, gz=${compressed.size}", compressed.size < rawJson.length / 4)
        assertEquals(snapshot.messages.size, restored.messages.size)
        assertEquals(snapshot.repeaters.size, restored.repeaters.size)
        assertEquals(snapshot.filters.muteChannels, restored.filters.muteChannels)
        assertEquals(false, restored.device.hasBattery)
    }
}
