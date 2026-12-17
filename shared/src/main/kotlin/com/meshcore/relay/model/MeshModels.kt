package com.meshcore.relay.model

import kotlinx.serialization.Serializable

@Serializable
enum class ConversationType {
    DM,
    ROOM,
    CHANNEL
}

@Serializable
enum class NodeType {
    UNKNOWN,
    CHAT,
    REPEATER,
    ROOM
}

@Serializable
data class PairedDeviceConfig(
    val address: String,
    val name: String,
    val hasBattery: Boolean = true,
    val lastConnectedMs: Long = 0L
)

@Serializable
data class MeshContact(
    val publicKeyHex: String,
    val prefixHex: String,
    val nodeType: NodeType,
    val name: String,
    val flags: Int = 0,
    val isFavorite: Boolean = false,
    val lastAdvertSec: Long = 0L,
    val outPathLen: Int = -1,
    val outPathHex: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val hasSavedPassword: Boolean = false,
    val offloadedAtMs: Long = 0L,
    val isOffloaded: Boolean = false
)

@Serializable
data class MeshChannel(
    val index: Int,
    val name: String,
    val isPublic: Boolean = false
)

@Serializable
data class MeshMessage(
    val id: String,
    val conversationId: String,
    val conversationTitle: String,
    val conversationType: ConversationType,
    val senderName: String,
    val senderPrefixHex: String = "",
    val text: String,
    val timestampSec: Long,
    val snr: Float? = null,
    val pathLen: Int = 255,
    val txtType: Int = 0,
    val isOutgoing: Boolean = false,
    val isAcked: Boolean = false,
    val expectedAckCrc: Long = 0L,
    val isRead: Boolean = false,
    val isMention: Boolean = false
)

@Serializable
data class DeviceStatus(
    val bleConnected: Boolean = false,
    val bleConnecting: Boolean = false,
    val deviceName: String = "Not paired",
    val deviceAddress: String = "",
    val hasBattery: Boolean = true,
    val selfName: String = "",
    val selfPubKeyHex: String = "",
    val firmwareModel: String = "",
    val firmwareVersion: String = "",
    val maxContacts: Int = 350,
    val deviceContactCount: Int = 0,
    val maxChannels: Int = 8,
    val batteryMv: Int = 0,
    val batteryPercent: Int = -1,
    val usedStorageKb: Long = 0L,
    val totalStorageKb: Long = 0L,
    val txPowerDbm: Int = 0,
    val maxTxPowerDbm: Int = 0,
    val radioFreqMhz: Double = 0.0,
    val radioBwKhz: Double = 0.0,
    val radioSf: Int = 0,
    val radioCr: Int = 0,
    val uptimeSecs: Long = 0L,
    val noiseFloorDbm: Int = 0,
    val lastRssiDbm: Int = 0,
    val lastSnrDb: Float = 0f,
    val lastUpdatedMs: Long = 0L,
    val lastError: String? = null
)

@Serializable
data class RepeaterNeighbour(
    val prefixHex: String,
    val name: String,
    val heardSecondsAgo: Long,
    val snrDb: Float
)

@Serializable
data class RepeaterState(
    val publicKeyHex: String,
    val name: String,
    val isLoggedIn: Boolean = false,
    val hasSavedPassword: Boolean = false,
    val hasLoggedInBefore: Boolean = false,
    val isPinned: Boolean = false,
    val isFavorite: Boolean = false,
    val isOffloaded: Boolean = false,
    val lastAdvertSec: Long = 0L,
    val batteryMv: Int = 0,
    val batteryPercent: Int = -1,
    val noiseFloorDbm: Int = 0,
    val lastRssiDbm: Int = 0,
    val lastSnrDb: Float = 0f,
    val txQueueLen: Int = 0,
    val uptimeSecs: Long = 0L,
    val airTimeSecs: Long = 0L,
    val packetsRecv: Long = 0L,
    val packetsSent: Long = 0L,
    val errEvents: Int = 0,
    val neighbours: List<RepeaterNeighbour> = emptyList(),
    val lastCliOutput: String = "",
    val pendingAction: String? = null,
    val lastActionFeedback: String? = null,
    val lastUpdatedMs: Long = 0L
)

@Serializable
data class NotificationFilterConfig(
    val muteAll: Boolean = false,
    val muteDms: Boolean = false,
    val muteMentions: Boolean = false,
    val muteRooms: Boolean = false,
    val muteChannels: Boolean = false,
    val muteDisconnectAlerts: Boolean = false,
    val disconnectAlertDelaySeconds: Int = 0,
    val mutedConversationIds: Set<String> = emptySet(),
    val watchOnlyMode: Boolean = false,
    val cooldownSeconds: Int = 0,
    val customKeywords: List<String> = emptyList(),
    val quickReplies: List<String> = listOf("Copy", "10-4", "On my way", "Check battery", "Standing by"),
    val updatedAtMs: Long = 0L
)

@Serializable
data class OffloadSettings(
    val autoOffloadMessages: Boolean = true,
    val autoOffloadNodes: Boolean = false,
    val nodeOffloadThresholdPercent: Int = 90
)

@Serializable
data class RelaySnapshot(
    val device: DeviceStatus = DeviceStatus(),
    val pairedDevices: List<PairedDeviceConfig> = emptyList(),
    val contacts: List<MeshContact> = emptyList(),
    val offloadedContactsCount: Int = 0,
    val archivedMessagesCount: Int = 0,
    val favoriteContactKeys: Set<String> = emptySet(),
    val channels: List<MeshChannel> = emptyList(),
    val messages: List<MeshMessage> = emptyList(),
    val repeaters: List<RepeaterState> = emptyList(),
    val filters: NotificationFilterConfig = NotificationFilterConfig(),
    val offloadSettings: OffloadSettings = OffloadSettings(),
    val unreadCount: Int = 0,
    val pinnedRepeaterKey: String? = null
)
