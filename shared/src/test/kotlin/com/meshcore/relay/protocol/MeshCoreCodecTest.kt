package com.meshcore.relay.protocol

import com.meshcore.relay.model.NodeType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MeshCoreCodecTest {

    @Test
    fun `buildAppStart encodes opcode version reserved and app name`() {
        val bytes = MeshCoreCodec.buildAppStart("Relay")
        assertEquals(MeshCoreConstants.Command.APP_START.toByte(), bytes[0])
        assertEquals(1.toByte(), bytes[1])
        assertEquals("Relay", String(bytes, 8, bytes.size - 8, Charsets.UTF_8))
    }

    @Test
    fun `decode BatteryAndStorage parses millivolts and KB`() {
        val bb = ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(MeshCoreConstants.Response.BATT_AND_STORAGE.toByte())
        bb.putShort(3920.toShort())
        bb.putInt(128)
        bb.putInt(1024)
        val decoded = MeshCoreCodec.decode(bb.array()) as MeshCoreFrame.BattAndStorage
        assertEquals(3920, decoded.batteryMv)
        assertEquals(128L, decoded.usedStorageKb)
        assertEquals(1024L, decoded.totalStorageKb)
        assertEquals(70, MeshCoreCodec.estimateLiIonPercent(decoded.batteryMv))
    }

    @Test
    fun `decode ChannelMsgRecvV3 parses snr channelIdx timestamp and text`() {
        val text = "Alice: Hello @Marto!"
        val bb = ByteBuffer.allocate(11 + text.length).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(MeshCoreConstants.Response.CHANNEL_MSG_RECV_V3.toByte())
        bb.put((-12).toByte()) // -3.0 dB
        bb.put(0); bb.put(0)
        bb.put(2.toByte()) // channel 2
        bb.put(0xFF.toByte())
        bb.put(0.toByte())
        bb.putInt(1700000000)
        bb.put(text.toByteArray(Charsets.UTF_8))

        val decoded = MeshCoreCodec.decode(bb.array()) as MeshCoreFrame.ChannelMsgRecv
        assertEquals(-3.0f, decoded.snrDb ?: 0f, 0.01f)
        assertEquals(2, decoded.channelIdx)
        assertEquals(1700000000L, decoded.senderTimestampSec)
        assertEquals(text, decoded.text)

        val (sender, body) = MeshCoreCodec.parseChannelSenderAndBody(decoded.text)
        assertEquals("Alice", sender)
        assertEquals("Hello @Marto!", body)
        assertTrue(MeshCoreCodec.isMentionForNode(body, "Marto", emptyList()))
        assertFalse(MeshCoreCodec.isMentionForNode("Nothing here", "Marto", emptyList()))
    }

    @Test
    fun `decode StatusResponse parses repeater telemetry`() {
        val bb = ByteBuffer.allocate(52).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(MeshCoreConstants.Push.STATUS_RESPONSE.toByte())
        bb.put(0) // reserved
        bb.put(byteArrayOf(1, 2, 3, 4, 5, 6))
        bb.putShort(4100.toShort()) // battMv
        bb.putShort(2.toShort()) // txQueue
        bb.putShort((-112).toShort()) // noiseFloor
        bb.putShort((-85).toShort()) // lastRssi
        bb.putInt(300) // pktsRecv
        bb.putInt(120) // pktsSent
        bb.putInt(45) // airTime
        bb.putInt(86400) // upTime
        bb.putInt(10); bb.putInt(20); bb.putInt(30); bb.putInt(40)
        bb.putShort(1.toShort()) // errEvents
        bb.putShort(28.toShort()) // lastSnr * 4 = 7.0 dB

        val decoded = MeshCoreCodec.decode(bb.array()) as MeshCoreFrame.StatusResponse
        assertEquals(4100, decoded.batteryMv)
        assertEquals(-112, decoded.noiseFloorDbm)
        assertEquals(-85, decoded.lastRssiDbm)
        assertEquals(7.0f, decoded.lastSnrDb, 0.01f)
        assertEquals(86400L, decoded.totalUpTimeSecs)
    }

    @Test
    fun `decode Contact parses repeater type and name`() {
        val bb = ByteBuffer.allocate(148).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(MeshCoreConstants.Response.CONTACT.toByte())
        val pubKey = ByteArray(32) { it.toByte() }
        bb.put(pubKey)
        bb.put(MeshCoreConstants.AdvType.REPEATER.toByte())
        bb.put(0)
        bb.put((-1).toByte())
        bb.put(ByteArray(64))
        val nameBytes = ByteArray(32)
        "HilltopRPT".toByteArray().copyInto(nameBytes)
        bb.put(nameBytes)
        bb.putInt(1700000100)
        bb.putInt(42_697_700)
        bb.putInt(23_321_900)
        bb.putInt(1700000100)

        val decoded = MeshCoreCodec.decode(bb.array()) as MeshCoreFrame.Contact
        assertArrayEquals(pubKey, decoded.publicKey)
        assertEquals(NodeType.REPEATER, decoded.nodeType)
        assertEquals("HilltopRPT", decoded.advName)
        assertEquals(42.6977, decoded.lat, 0.0001)
    }

    @Test
    fun `parseNeighboursResponse decodes multiple neighbours`() {
        val out = ByteArrayOutputStream()
        val bb = ByteBuffer.allocate(4 + (8 + 4 + 1)).order(ByteOrder.LITTLE_ENDIAN)
        bb.putShort(1.toShort())
        bb.putShort(1.toShort())
        bb.put(byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte(), 1, 2, 3, 4))
        bb.putInt(42)
        bb.put(24.toByte()) // 6.0 dB
        out.write(bb.array())

        val result = MeshCoreCodec.parseNeighboursResponse(out.toByteArray(), 8)
        assertEquals(1, result.totalCount)
        assertEquals(1, result.entries.size)
        assertEquals(42L, result.entries[0].heardSecondsAgo)
        assertEquals(6.0f, result.entries[0].snrDb, 0.01f)
    }
}
