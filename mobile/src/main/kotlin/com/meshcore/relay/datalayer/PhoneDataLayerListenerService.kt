package com.meshcore.relay.datalayer

import android.content.Intent
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.meshcore.relay.ble.MeshCoreBleService
import com.meshcore.relay.data.RelayRepository
import com.meshcore.relay.model.NotificationFilterConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class PhoneDataLayerListenerService : WearableListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    override fun onCapabilityChanged(capabilityInfo: CapabilityInfo) {
        super.onCapabilityChanged(capabilityInfo)
        MeshCoreBleService.instance?.wearBridge?.refreshWatchConnection()
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val dataStr = String(messageEvent.data, Charsets.UTF_8)
        val repo = RelayRepository.getInstance(applicationContext)

        scope.launch {
            repo.ensureLoaded()
            val service = MeshCoreBleService.instance
            if (service == null && repo.pairedAddress.value.isNotBlank()) {
                val startIntent = Intent(applicationContext, MeshCoreBleService::class.java).apply {
                    action = MeshCoreBleService.ACTION_START_RELAY
                }
                applicationContext.startForegroundService(startIntent)
            }

            val bridge = service?.wearBridge ?: WearRelayBridge(applicationContext)

            when (messageEvent.path) {
                DataLayerPaths.CMD_SYNC_NOW -> {
                    // Push current cached state immediately so Watch UI populates instantly
                    bridge.pushSnapshotNow(
                        snapshot = repo.snapshot.value,
                        alsoDirectMessage = true,
                        targetNodeId = messageEvent.sourceNodeId
                    )
                    bridge.pushFiltersSync(repo.snapshot.value.filters)
                    // Then refresh live BLE telemetry if radio is connected
                    service?.bleManager?.let { ble ->
                        if (repo.snapshot.value.device.bleConnected) {
                            ble.refreshTelemetry()
                            bridge.pushSnapshotNow(
                                snapshot = repo.snapshot.value,
                                alsoDirectMessage = true,
                                targetNodeId = messageEvent.sourceNodeId
                            )
                        }
                    }
                }
                DataLayerPaths.CMD_SEND_DM -> {
                    val obj = json.parseToJsonElement(dataStr).jsonObject
                    val key = obj["pubKeyHex"]?.jsonPrimitive?.content.orEmpty()
                    val text = obj["text"]?.jsonPrimitive?.content.orEmpty()
                    if (key.isNotBlank() && text.isNotBlank()) {
                        service?.bleManager?.sendDirectMessage(key, text)
                    }
                }
                DataLayerPaths.CMD_SEND_CHANNEL -> {
                    val obj = json.parseToJsonElement(dataStr).jsonObject
                    val idx = obj["channelIdx"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                    val text = obj["text"]?.jsonPrimitive?.content.orEmpty()
                    if (text.isNotBlank()) {
                        service?.bleManager?.sendChannelMessage(idx, text)
                    }
                }
                DataLayerPaths.CMD_SEND_ADVERT -> {
                    val flood = dataStr == "flood"
                    service?.bleManager?.sendSelfAdvert(flood)
                }
                DataLayerPaths.CMD_MARK_READ -> {
                    if (dataStr == "__ALL__") repo.markAllRead() else repo.markConversationRead(dataStr)
                    bridge.pushSnapshotNow(repo.snapshot.value, alsoDirectMessage = true)
                }
                DataLayerPaths.CMD_REPEATER_LOGIN -> {
                    val obj = json.parseToJsonElement(dataStr).jsonObject
                    val key = obj["pubKeyHex"]?.jsonPrimitive?.content.orEmpty()
                    val pwd = obj["password"]?.jsonPrimitive?.content
                    if (key.isNotBlank()) {
                        service?.bleManager?.loginRepeater(key, pwd)
                    }
                }
                DataLayerPaths.CMD_REPEATER_STATUS -> {
                    if (dataStr.isNotBlank()) {
                        service?.bleManager?.requestRepeaterStatus(dataStr)
                    }
                }
                DataLayerPaths.CMD_REPEATER_NEIGHBOURS -> {
                    if (dataStr.isNotBlank()) {
                        service?.bleManager?.requestRepeaterNeighbours(dataStr)
                    }
                }
                DataLayerPaths.CMD_REPEATER_CLI -> {
                    val obj = json.parseToJsonElement(dataStr).jsonObject
                    val key = obj["pubKeyHex"]?.jsonPrimitive?.content.orEmpty()
                    val cmd = obj["command"]?.jsonPrimitive?.content.orEmpty()
                    if (key.isNotBlank() && cmd.isNotBlank()) {
                        service?.bleManager?.sendRepeaterCli(key, cmd)
                    }
                }
                DataLayerPaths.CMD_PIN_REPEATER -> {
                    if (dataStr.isNotBlank()) {
                        repo.pinRepeater(dataStr)
                        bridge.pushSnapshotNow(repo.snapshot.value, alsoDirectMessage = true)
                    }
                }
                DataLayerPaths.CMD_UPDATE_FILTERS -> {
                    runCatching {
                        val cfg = json.decodeFromString<NotificationFilterConfig>(dataStr)
                        repo.updateFilters(cfg, preserveTimestamp = true)
                        bridge.pushFiltersSync(repo.snapshot.value.filters, targetNodeIdToSkip = messageEvent.sourceNodeId)
                        bridge.pushSnapshotNow(repo.snapshot.value, alsoDirectMessage = false)
                    }
                }
                DataLayerPaths.CMD_MUTE_CONVERSATION -> {
                    if (dataStr.isNotBlank()) {
                        repo.toggleConversationMute(dataStr)
                        bridge.pushFiltersSync(repo.snapshot.value.filters)
                        bridge.pushSnapshotNow(repo.snapshot.value, alsoDirectMessage = true)
                    }
                }
                DataLayerPaths.CMD_SET_TX_POWER -> {
                    val dbm = dataStr.toIntOrNull()
                    if (dbm != null) {
                        service?.bleManager?.setTxPower(dbm)
                    }
                }
                DataLayerPaths.CMD_RECONNECT_BLE -> {
                    val addr = repo.pairedAddress.value
                    if (addr.isNotBlank()) {
                        service?.bleManager?.connect(addr)
                    }
                }
            }
        }
    }
}
