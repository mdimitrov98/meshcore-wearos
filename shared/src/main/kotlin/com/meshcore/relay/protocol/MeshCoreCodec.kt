package com.meshcore.relay.protocol

import com.meshcore.relay.model.NodeType
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

sealed interface MeshCoreFrame {
    data class Ok(val value: Long? = null) : MeshCoreFrame
    data class Err(val code: Int? = null) : MeshCoreFrame
    data class ContactsStart(val count: Long) : MeshCoreFrame
    data class Contact(
        val publicKey: ByteArray,
        val type: Int,
        val flags: Int,
        val outPathLen: Int,
        val outPath: ByteArray,
        val advName: String,
        val lastAdvertSec: Long,
        val lat: Double,
        val lon: Double,
        val lastModSec: Long
    ) : MeshCoreFrame {
        val isFavorite: Boolean get() = (flags and MeshCoreConstants.ContactFlags.FAVOURITE) != 0
        val nodeType: NodeType
            get() = when (type) {
                MeshCoreConstants.AdvType.CHAT -> NodeType.CHAT
                MeshCoreConstants.AdvType.REPEATER -> NodeType.REPEATER
                MeshCoreConstants.AdvType.ROOM -> NodeType.ROOM
                else -> NodeType.UNKNOWN
            }
    }
    data class EndOfContacts(val mostRecentLastModSec: Long) : MeshCoreFrame
    data class SelfInfo(
        val advType: Int,
        val txPower: Int,
        val maxTxPower: Int,
        val publicKey: ByteArray,
        val lat: Double,
        val lon: Double,
        val manualAddContacts: Boolean,
        val radioFreqKhz: Long,
        val radioBwHz: Long,
        val radioSf: Int,
        val radioCr: Int,
        val name: String
    ) : MeshCoreFrame
    data class Sent(val result: Int, val expectedAckCrc: Long, val estTimeoutMs: Long) : MeshCoreFrame
    data class ContactMsgRecv(
        val pubKeyPrefix: ByteArray,
        val pathLen: Int,
        val txtType: Int,
        val senderTimestampSec: Long,
        val senderPrefix: ByteArray?,
        val text: String,
        val snrDb: Float?
    ) : MeshCoreFrame
    data class ChannelMsgRecv(
        val channelIdx: Int,
        val pathLen: Int,
        val txtType: Int,
        val senderTimestampSec: Long,
        val text: String,
        val snrDb: Float?
    ) : MeshCoreFrame
    data class CurrTime(val epochSec: Long) : MeshCoreFrame
    data object NoMoreMessages : MeshCoreFrame
    data class BattAndStorage(
        val batteryMv: Int,
        val usedStorageKb: Long,
        val totalStorageKb: Long
    ) : MeshCoreFrame
    data class DeviceInfo(
        val firmwareVer: Int,
        val maxContacts: Int,
        val maxChannels: Int,
        val fwBuildDate: String,
        val model: String,
        val version: String
    ) : MeshCoreFrame
    data class ChannelInfo(val channelIdx: Int, val name: String, val secret: ByteArray) : MeshCoreFrame
    data class StatsCore(
        val batteryMv: Int,
        val uptimeSecs: Long,
        val errors: Int,
        val queueLen: Int
    ) : MeshCoreFrame
    data class StatsRadio(
        val noiseFloorDbm: Int,
        val lastRssiDbm: Int,
        val lastSnrDb: Float,
        val txAirSecs: Long,
        val rxAirSecs: Long
    ) : MeshCoreFrame
    data class SendConfirmed(val ackCode: Long, val roundTripMs: Long) : MeshCoreFrame
    data object MsgWaiting : MeshCoreFrame
    data class LoginSuccess(val pubKeyPrefix: ByteArray) : MeshCoreFrame
    data class LoginFail(val pubKeyPrefix: ByteArray) : MeshCoreFrame
    data class StatusResponse(
        val pubKeyPrefix: ByteArray,
        val batteryMv: Int,
        val currTxQueueLen: Int,
        val noiseFloorDbm: Int,
        val lastRssiDbm: Int,
        val packetsRecv: Long,
        val packetsSent: Long,
        val totalAirTimeSecs: Long,
        val totalUpTimeSecs: Long,
        val errEvents: Int,
        val lastSnrDb: Float
    ) : MeshCoreFrame
    data class BinaryResponse(val tag: Long, val payload: ByteArray) : MeshCoreFrame
    data class AdvertPush(val publicKey: ByteArray) : MeshCoreFrame
    data class ContactDeletedPush(val publicKey: ByteArray) : MeshCoreFrame
    data object ContactsFullPush : MeshCoreFrame
    data class Unknown(val code: Int, val raw: ByteArray) : MeshCoreFrame
}

data class NeighbourEntry(
    val pubKeyPrefix: ByteArray,
    val heardSecondsAgo: Long,
    val snrDb: Float
)

data class NeighboursResult(
    val totalCount: Int,
    val entries: List<NeighbourEntry>
)

object MeshCoreCodec {

    fun buildAppStart(appName: String = "MeshCoreRelay"): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(MeshCoreConstants.Command.APP_START)
        out.write(1) // appVer
        out.write(ByteArray(6)) // reserved
        out.write(appName.toByteArray(Charsets.UTF_8))
        return out.toByteArray()
    }

    fun buildDeviceQuery(targetVersion: Int = MeshCoreConstants.SUPPORTED_PROTOCOL_VERSION): ByteArray =
        byteArrayOf(MeshCoreConstants.Command.DEVICE_QUERY.toByte(), targetVersion.toByte())

    fun buildGetContacts(sinceEpochSec: Long? = null): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(MeshCoreConstants.Command.GET_CONTACTS)
        if (sinceEpochSec != null && sinceEpochSec > 0L) {
            out.writeUInt32LE(sinceEpochSec)
        }
        return out.toByteArray()
    }

    fun buildSetDeviceTime(epochSec: Long): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(MeshCoreConstants.Command.SET_DEVICE_TIME)
        out.writeUInt32LE(epochSec)
        return out.toByteArray()
    }

    fun buildSendSelfAdvert(flood: Boolean): ByteArray =
        byteArrayOf(
            MeshCoreConstants.Command.SEND_SELF_ADVERT.toByte(),
            (if (flood) MeshCoreConstants.SelfAdvertType.FLOOD else MeshCoreConstants.SelfAdvertType.ZERO_HOP).toByte()
        )

    fun buildSyncNextMessage(): ByteArray =
        byteArrayOf(MeshCoreConstants.Command.SYNC_NEXT_MESSAGE.toByte())

    fun buildGetBatteryAndStorage(): ByteArray =
        byteArrayOf(MeshCoreConstants.Command.GET_BATT_AND_STORAGE.toByte())

    fun buildGetChannel(channelIdx: Int): ByteArray =
        byteArrayOf(MeshCoreConstants.Command.GET_CHANNEL.toByte(), channelIdx.toByte())

    fun buildGetStats(statsType: Int): ByteArray =
        byteArrayOf(MeshCoreConstants.Command.GET_STATS.toByte(), statsType.toByte())

    fun buildSetTxPower(txPowerDbm: Int): ByteArray =
        byteArrayOf(MeshCoreConstants.Command.SET_TX_POWER.toByte(), txPowerDbm.toByte())

    fun buildRemoveContact(publicKey: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(MeshCoreConstants.Command.REMOVE_CONTACT)
        val key32 = ByteArray(32)
        publicKey.copyInto(key32, endIndex = minOf(32, publicKey.size))
        out.write(key32)
        return out.toByteArray()
    }

    fun buildAddUpdateContact(
        publicKey: ByteArray,
        type: Int,
        flags: Int,
        outPathLen: Int,
        outPath: ByteArray,
        advName: String,
        lastAdvertSec: Long,
        lat: Double,
        lon: Double
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(MeshCoreConstants.Command.ADD_UPDATE_CONTACT)
        val key32 = ByteArray(32)
        publicKey.copyInto(key32, endIndex = minOf(32, publicKey.size))
        out.write(key32)
        out.write(type and 0xFF)
        out.write(flags and 0xFF)
        out.write(outPathLen and 0xFF)
        val path64 = ByteArray(64)
        outPath.copyInto(path64, endIndex = minOf(64, outPath.size))
        out.write(path64)
        val name32 = ByteArray(32)
        val nameBytes = advName.toByteArray(Charsets.UTF_8)
        nameBytes.copyInto(name32, endIndex = minOf(31, nameBytes.size))
        out.write(name32)
        out.writeUInt32LE(lastAdvertSec)
        out.writeUInt32LE((lat * 1_000_000.0).roundToInt().toLong() and 0xFFFFFFFFL)
        out.writeUInt32LE((lon * 1_000_000.0).roundToInt().toLong() and 0xFFFFFFFFL)
        return out.toByteArray()
    }

    fun buildSendTxtMsg(
        txtType: Int,
        attempt: Int,
        timestampSec: Long,
        pubKeyBytes: ByteArray,
        text: String
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(MeshCoreConstants.Command.SEND_TXT_MSG)
        out.write(txtType)
        out.write(attempt)
        out.writeUInt32LE(timestampSec)
        val prefix = ByteArray(6)
        pubKeyBytes.copyInto(prefix, endIndex = minOf(6, pubKeyBytes.size))
        out.write(prefix)
        out.write(text.toByteArray(Charsets.UTF_8))
        return out.toByteArray()
    }

    fun buildSendChannelTxtMsg(
        channelIdx: Int,
        timestampSec: Long,
        text: String
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(MeshCoreConstants.Command.SEND_CHANNEL_TXT_MSG)
        out.write(MeshCoreConstants.TxtType.PLAIN)
        out.write(channelIdx)
        out.writeUInt32LE(timestampSec)
        out.write(text.toByteArray(Charsets.UTF_8))
        return out.toByteArray()
    }

    fun buildSendLogin(publicKey: ByteArray, password: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(MeshCoreConstants.Command.SEND_LOGIN)
        val key32 = ByteArray(32)
        publicKey.copyInto(key32, endIndex = minOf(32, publicKey.size))
        out.write(key32)
        val pwdBytes = password.take(15).toByteArray(Charsets.UTF_8)
        out.write(pwdBytes)
        return out.toByteArray()
    }

    fun buildSendStatusReq(publicKey: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(MeshCoreConstants.Command.SEND_STATUS_REQ)
        val key32 = ByteArray(32)
        publicKey.copyInto(key32, endIndex = minOf(32, publicKey.size))
        out.write(key32)
        return out.toByteArray()
    }

    fun buildGetNeighboursBinaryReq(
        publicKey: ByteArray,
        count: Int = 12,
        offset: Int = 0,
        orderBy: Int = 2, // strongest first
        pubKeyPrefixLength: Int = 8,
        randomNonce: Long = System.nanoTime() and 0xFFFFFFFFL
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(MeshCoreConstants.Command.SEND_BINARY_REQ)
        val key32 = ByteArray(32)
        publicKey.copyInto(key32, endIndex = minOf(32, publicKey.size))
        out.write(key32)
        out.write(MeshCoreConstants.BinaryReqType.GET_NEIGHBOURS)
        out.write(0) // request_version = 0
        out.write(count.coerceIn(1, 32))
        out.writeUInt16LE(offset)
        out.write(orderBy)
        out.write(pubKeyPrefixLength)
        out.writeUInt32LE(randomNonce)
        return out.toByteArray()
    }

    fun decode(frame: ByteArray): MeshCoreFrame {
        if (frame.isEmpty()) return MeshCoreFrame.Unknown(-1, frame)
        val code = frame[0].toInt() and 0xFF
        val buf = ByteBuffer.wrap(frame, 1, frame.size - 1).order(ByteOrder.LITTLE_ENDIAN)

        return try {
            when (code) {
                MeshCoreConstants.Response.OK -> {
                    val value = if (buf.remaining() >= 4) buf.getInt().toUInt().toLong() else null
                    MeshCoreFrame.Ok(value)
                }
                MeshCoreConstants.Response.ERR -> {
                    val errCode = if (buf.remaining() >= 1) buf.get().toInt() and 0xFF else null
                    MeshCoreFrame.Err(errCode)
                }
                MeshCoreConstants.Response.CONTACTS_START -> {
                    MeshCoreFrame.ContactsStart(buf.getInt().toUInt().toLong())
                }
                MeshCoreConstants.Response.CONTACT -> {
                    val pubKey = ByteArray(32).also { buf.get(it) }
                    val type = buf.get().toInt() and 0xFF
                    val flags = buf.get().toInt() and 0xFF
                    val outPathLen = buf.get().toInt()
                    val outPath = ByteArray(64).also { buf.get(it) }
                    val advName = buf.readCString(32)
                    val lastAdvert = buf.getInt().toUInt().toLong()
                    val lat = buf.getInt() / 1_000_000.0
                    val lon = buf.getInt() / 1_000_000.0
                    val lastMod = if (buf.remaining() >= 4) buf.getInt().toUInt().toLong() else lastAdvert
                    MeshCoreFrame.Contact(pubKey, type, flags, outPathLen, outPath, advName, lastAdvert, lat, lon, lastMod)
                }
                MeshCoreConstants.Response.END_OF_CONTACTS -> {
                    val lastMod = if (buf.remaining() >= 4) buf.getInt().toUInt().toLong() else 0L
                    MeshCoreFrame.EndOfContacts(lastMod)
                }
                MeshCoreConstants.Response.SELF_INFO -> {
                    val advType = buf.get().toInt() and 0xFF
                    val txPower = buf.get().toInt() and 0xFF
                    val maxTxPower = buf.get().toInt() and 0xFF
                    val pubKey = ByteArray(32).also { buf.get(it) }
                    val lat = buf.getInt() / 1_000_000.0
                    val lon = buf.getInt() / 1_000_000.0
                    buf.position(buf.position() + 3) // reserved / flags
                    val manualAdd = (buf.get().toInt() and 0xFF) > 0
                    val radioFreq = buf.getInt().toUInt().toLong()
                    val radioBw = buf.getInt().toUInt().toLong()
                    val radioSf = buf.get().toInt() and 0xFF
                    val radioCr = buf.get().toInt() and 0xFF
                    val name = buf.readRemainingUtf8()
                    MeshCoreFrame.SelfInfo(
                        advType, txPower, maxTxPower, pubKey, lat, lon,
                        manualAdd, radioFreq, radioBw, radioSf, radioCr, name
                    )
                }
                MeshCoreConstants.Response.SENT -> {
                    val result = buf.get().toInt()
                    val ackCrc = buf.getInt().toUInt().toLong()
                    val estTimeout = buf.getInt().toUInt().toLong()
                    MeshCoreFrame.Sent(result, ackCrc, estTimeout)
                }
                MeshCoreConstants.Response.CONTACT_MSG_RECV,
                MeshCoreConstants.Response.CONTACT_MSG_RECV_V3 -> {
                    val isV3 = code == MeshCoreConstants.Response.CONTACT_MSG_RECV_V3
                    val snr = if (isV3) {
                        val s = buf.get().toInt() / 4.0f
                        buf.get(); buf.get() // reserved1, reserved2
                        s
                    } else null
                    val prefix = ByteArray(6).also { buf.get(it) }
                    val pathLen = buf.get().toInt() and 0xFF
                    val txtType = buf.get().toInt() and 0xFF
                    val timestamp = buf.getInt().toUInt().toLong()
                    val senderPrefix = if (txtType == MeshCoreConstants.TxtType.SIGNED_PLAIN && buf.remaining() >= 4) {
                        ByteArray(4).also { buf.get(it) }
                    } else null
                    val text = buf.readRemainingUtf8()
                    MeshCoreFrame.ContactMsgRecv(prefix, pathLen, txtType, timestamp, senderPrefix, text, snr)
                }
                MeshCoreConstants.Response.CHANNEL_MSG_RECV,
                MeshCoreConstants.Response.CHANNEL_MSG_RECV_V3 -> {
                    val isV3 = code == MeshCoreConstants.Response.CHANNEL_MSG_RECV_V3
                    val snr = if (isV3) {
                        val s = buf.get().toInt() / 4.0f
                        buf.get(); buf.get()
                        s
                    } else null
                    val channelIdx = buf.get().toInt() and 0xFF
                    val pathLen = buf.get().toInt() and 0xFF
                    val txtType = buf.get().toInt() and 0xFF
                    val timestamp = buf.getInt().toUInt().toLong()
                    val text = buf.readRemainingUtf8()
                    MeshCoreFrame.ChannelMsgRecv(channelIdx, pathLen, txtType, timestamp, text, snr)
                }
                MeshCoreConstants.Response.CURR_TIME -> {
                    MeshCoreFrame.CurrTime(buf.getInt().toUInt().toLong())
                }
                MeshCoreConstants.Response.NO_MORE_MESSAGES -> MeshCoreFrame.NoMoreMessages
                MeshCoreConstants.Response.BATT_AND_STORAGE -> {
                    val mv = buf.getShort().toInt() and 0xFFFF
                    val used = if (buf.remaining() >= 4) buf.getInt().toUInt().toLong() else 0L
                    val total = if (buf.remaining() >= 4) buf.getInt().toUInt().toLong() else 0L
                    MeshCoreFrame.BattAndStorage(mv, used, total)
                }
                MeshCoreConstants.Response.DEVICE_INFO -> {
                    val fwVer = buf.get().toInt() and 0xFF
                    if (fwVer >= 3 && buf.remaining() >= 78) {
                        val maxContacts = (buf.get().toInt() and 0xFF) * 2
                        val maxChannels = buf.get().toInt() and 0xFF
                        buf.getInt() // blePin
                        val buildDate = buf.readCString(12)
                        val model = buf.readCString(40)
                        val version = buf.readRemainingUtf8().take(20)
                        MeshCoreFrame.DeviceInfo(fwVer, maxContacts, maxChannels, buildDate, model, version)
                    } else {
                        if (buf.remaining() >= 6) buf.position(buf.position() + 6)
                        val buildDate = if (buf.remaining() >= 12) buf.readCString(12) else ""
                        val model = buf.readRemainingUtf8()
                        MeshCoreFrame.DeviceInfo(fwVer, 32, 8, buildDate, model, "v$fwVer")
                    }
                }
                MeshCoreConstants.Response.CHANNEL_INFO -> {
                    val idx = buf.get().toInt() and 0xFF
                    val name = buf.readCString(32)
                    val secret = if (buf.remaining() >= 16) ByteArray(16).also { buf.get(it) } else ByteArray(0)
                    MeshCoreFrame.ChannelInfo(idx, name, secret)
                }
                MeshCoreConstants.Response.STATS -> {
                    val statsType = buf.get().toInt() and 0xFF
                    when (statsType) {
                        MeshCoreConstants.StatsType.CORE -> MeshCoreFrame.StatsCore(
                            batteryMv = buf.getShort().toInt() and 0xFFFF,
                            uptimeSecs = buf.getInt().toUInt().toLong(),
                            errors = buf.getShort().toInt() and 0xFFFF,
                            queueLen = buf.get().toInt() and 0xFF
                        )
                        MeshCoreConstants.StatsType.RADIO -> MeshCoreFrame.StatsRadio(
                            noiseFloorDbm = buf.getShort().toInt(),
                            lastRssiDbm = buf.get().toInt(),
                            lastSnrDb = buf.get().toInt() / 4.0f,
                            txAirSecs = buf.getInt().toUInt().toLong(),
                            rxAirSecs = buf.getInt().toUInt().toLong()
                        )
                        else -> MeshCoreFrame.Unknown(code, frame)
                    }
                }
                MeshCoreConstants.Push.SEND_CONFIRMED -> {
                    val ack = buf.getInt().toUInt().toLong()
                    val rtt = buf.getInt().toUInt().toLong()
                    MeshCoreFrame.SendConfirmed(ack, rtt)
                }
                MeshCoreConstants.Push.MSG_WAITING -> MeshCoreFrame.MsgWaiting
                MeshCoreConstants.Push.LOGIN_SUCCESS -> {
                    buf.get() // reserved
                    val prefix = ByteArray(6).also { buf.get(it) }
                    MeshCoreFrame.LoginSuccess(prefix)
                }
                MeshCoreConstants.Push.LOGIN_FAIL -> {
                    if (buf.remaining() >= 7) {
                        buf.get()
                        val prefix = ByteArray(6).also { buf.get(it) }
                        MeshCoreFrame.LoginFail(prefix)
                    } else {
                        MeshCoreFrame.LoginFail(ByteArray(0))
                    }
                }
                MeshCoreConstants.Push.STATUS_RESPONSE -> {
                    buf.get() // reserved
                    val prefix = ByteArray(6).also { buf.get(it) }
                    val battMv = buf.getShort().toInt() and 0xFFFF
                    val txQueue = buf.getShort().toInt() and 0xFFFF
                    val noiseFloor = buf.getShort().toInt()
                    val lastRssi = buf.getShort().toInt()
                    val pktsRecv = buf.getInt().toUInt().toLong()
                    val pktsSent = buf.getInt().toUInt().toLong()
                    val airTime = buf.getInt().toUInt().toLong()
                    val upTime = buf.getInt().toUInt().toLong()
                    // Skip n_sent_flood, n_sent_direct, n_recv_flood, n_recv_direct (16 bytes)
                    if (buf.remaining() >= 16) buf.position(buf.position() + 16)
                    val errEvents = if (buf.remaining() >= 2) buf.getShort().toInt() and 0xFFFF else 0
                    val lastSnr = if (buf.remaining() >= 2) buf.getShort().toInt() / 4.0f else 0f
                    MeshCoreFrame.StatusResponse(
                        pubKeyPrefix = prefix,
                        batteryMv = battMv,
                        currTxQueueLen = txQueue,
                        noiseFloorDbm = noiseFloor,
                        lastRssiDbm = lastRssi,
                        packetsRecv = pktsRecv,
                        packetsSent = pktsSent,
                        totalAirTimeSecs = airTime,
                        totalUpTimeSecs = upTime,
                        errEvents = errEvents,
                        lastSnrDb = lastSnr
                    )
                }
                MeshCoreConstants.Push.BINARY_RESPONSE -> {
                    buf.get() // reserved
                    val tag = buf.getInt().toUInt().toLong()
                    val payload = ByteArray(buf.remaining()).also { buf.get(it) }
                    MeshCoreFrame.BinaryResponse(tag, payload)
                }
                MeshCoreConstants.Push.ADVERT,
                MeshCoreConstants.Push.NEW_ADVERT -> {
                    val pubKey = ByteArray(32).also { buf.get(it) }
                    MeshCoreFrame.AdvertPush(pubKey)
                }
                MeshCoreConstants.Push.CONTACT_DELETED -> {
                    val pubKey = ByteArray(32).also { buf.get(it) }
                    MeshCoreFrame.ContactDeletedPush(pubKey)
                }
                MeshCoreConstants.Push.CONTACTS_FULL -> MeshCoreFrame.ContactsFullPush
                else -> MeshCoreFrame.Unknown(code, frame)
            }
        } catch (_: Exception) {
            MeshCoreFrame.Unknown(code, frame)
        }
    }

    fun parseNeighboursResponse(payload: ByteArray, pubKeyPrefixLen: Int = 8): NeighboursResult {
        if (payload.size < 4) return NeighboursResult(0, emptyList())
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        val total = buf.getShort().toInt() and 0xFFFF
        val count = buf.getShort().toInt() and 0xFFFF
        val list = mutableListOf<NeighbourEntry>()
        val entrySize = pubKeyPrefixLen + 4 + 1
        for (i in 0 until count) {
            if (buf.remaining() < entrySize) break
            val prefix = ByteArray(pubKeyPrefixLen).also { buf.get(it) }
            val heardAgo = buf.getInt().toUInt().toLong()
            val snr = buf.get().toInt() / 4.0f
            list.add(NeighbourEntry(prefix, heardAgo, snr))
        }
        return NeighboursResult(total, list)
    }

    fun parseChannelSenderAndBody(rawText: String): Pair<String, String> {
        val idx = rawText.indexOf(": ")
        return if (idx in 1..32) {
            rawText.substring(0, idx).trim() to rawText.substring(idx + 2)
        } else {
            "Mesh" to rawText
        }
    }

    fun isMentionForNode(text: String, selfName: String, customKeywords: List<String>): Boolean {
        val lower = text.lowercase()
        if (selfName.isNotBlank()) {
            val selfLower = selfName.trim().lowercase()
            if (lower.contains("@$selfLower") ||
                Regex("(^|\\W)${Regex.escape(selfLower)}(\\W|$)").containsMatchIn(lower)
            ) {
                return true
            }
        }
        return customKeywords.any { kw -> kw.isNotBlank() && lower.contains(kw.trim().lowercase()) }
    }

    fun estimateLiIonPercent(millivolts: Int): Int {
        if (millivolts <= 0) return -1
        if (millivolts >= 4200) return 100
        if (millivolts <= 3100) return 0
        val points = arrayOf(
            3100 to 0,
            3450 to 5,
            3600 to 15,
            3700 to 30,
            3800 to 50,
            3920 to 70,
            4050 to 88,
            4150 to 96,
            4200 to 100
        )
        for (i in 0 until points.size - 1) {
            val (v1, p1) = points[i]
            val (v2, p2) = points[i + 1]
            if (millivolts in v1..v2) {
                val ratio = (millivolts - v1).toFloat() / (v2 - v1).toFloat()
                return (p1 + ratio * (p2 - p1)).roundToInt().coerceIn(0, 100)
            }
        }
        return 0
    }

    fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        val len = clean.length / 2
        return ByteArray(len) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun ByteArrayOutputStream.writeUInt16LE(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeUInt32LE(value: Long) {
        write((value and 0xFF).toInt())
        write(((value shr 8) and 0xFF).toInt())
        write(((value shr 16) and 0xFF).toInt())
        write(((value shr 24) and 0xFF).toInt())
    }

    private fun ByteBuffer.readCString(fieldLen: Int): String {
        val len = minOf(fieldLen, remaining())
        val bytes = ByteArray(len)
        get(bytes)
        val nul = bytes.indexOf(0)
        val actual = if (nul >= 0) nul else len
        return String(bytes, 0, actual, Charsets.UTF_8).trim()
    }

    private fun ByteBuffer.readRemainingUtf8(): String {
        val bytes = ByteArray(remaining())
        get(bytes)
        val nul = bytes.indexOf(0)
        val actual = if (nul >= 0) nul else bytes.size
        return String(bytes, 0, actual, Charsets.UTF_8)
    }
}
