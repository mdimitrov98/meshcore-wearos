package com.meshcore.relay.wear

import android.content.ComponentName
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import com.meshcore.relay.datalayer.DataCompression
import com.meshcore.relay.datalayer.DataLayerPaths
import com.meshcore.relay.model.NotificationFilterConfig
import com.meshcore.relay.model.RelaySnapshot
import com.meshcore.relay.wear.complications.DeviceBatteryComplicationService
import com.meshcore.relay.wear.complications.RepeaterBatteryComplicationService
import com.meshcore.relay.wear.complications.UnreadCountComplicationService
import com.meshcore.relay.wear.tile.MeshQuickTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val Context.watchDataStore by preferencesDataStore(name = "meshcore_watch_store")

class WatchRepository private constructor(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val messageClient by lazy { Wearable.getMessageClient(context) }
    private val dataClient by lazy { Wearable.getDataClient(context) }
    private val capabilityClient by lazy { Wearable.getCapabilityClient(context) }
    private val nodeClient by lazy { Wearable.getNodeClient(context) }

    private val _snapshot = MutableStateFlow(RelaySnapshot())
    val snapshot: StateFlow<RelaySnapshot> = _snapshot.asStateFlow()

    private val _phoneConnected = MutableStateFlow(false)
    val phoneConnected: StateFlow<Boolean> = _phoneConnected.asStateFlow()

    @Volatile
    private var loaded = false

    private object Keys {
        val SNAPSHOT = stringPreferencesKey("snapshot_json")
        val FILTERS = stringPreferencesKey("filters_json")
    }

    private val liveDataListener = DataClient.OnDataChangedListener { events ->
        for (event in events) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            val path = event.dataItem.uri.path
            val map = DataMapItem.fromDataItem(event.dataItem).dataMap
            when (path) {
                DataLayerPaths.DATA_SNAPSHOT -> {
                    val gz = map.getByteArray(DataLayerPaths.KEY_PAYLOAD_GZ)
                    if (gz != null) {
                        updateFromCompressedBytes(gz)
                    } else {
                        map.getString(DataLayerPaths.KEY_PAYLOAD_JSON)?.let { updateFromJson(it) }
                    }
                }
                DataLayerPaths.DATA_FILTERS -> {
                    map.getString(DataLayerPaths.KEY_PAYLOAD_JSON)?.let { updateFiltersFromJson(it) }
                }
            }
        }
    }

    private val liveMessageListener = MessageClient.OnMessageReceivedListener { event ->
        when (event.path) {
            DataLayerPaths.EVENT_SNAPSHOT_SYNC -> updateFromCompressedBytes(event.data)
            DataLayerPaths.EVENT_FILTERS_SYNC -> updateFiltersFromJson(String(event.data, Charsets.UTF_8))
        }
    }

    fun startLiveListeners() {
        runCatching {
            dataClient.addListener(liveDataListener)
            messageClient.addListener(liveMessageListener)
        }
        scope.launch {
            pullLatestDataItem()
            requestSyncNow()
        }
    }

    fun stopLiveListeners() {
        runCatching {
            dataClient.removeListener(liveDataListener)
            messageClient.removeListener(liveMessageListener)
        }
    }

    suspend fun ensureLoaded() {
        if (!loaded) {
            val prefs = context.watchDataStore.data.first()
            val cached = prefs[Keys.SNAPSHOT]?.let {
                runCatching { json.decodeFromString<RelaySnapshot>(it) }.getOrNull()
            }
            val cachedFilters = prefs[Keys.FILTERS]?.let {
                runCatching { json.decodeFromString<NotificationFilterConfig>(it) }.getOrNull()
            }
            if (cached != null) {
                _snapshot.value = if (cachedFilters != null && cachedFilters.updatedAtMs > cached.filters.updatedAtMs) {
                    cached.copy(filters = cachedFilters)
                } else {
                    cached
                }
            } else if (cachedFilters != null) {
                _snapshot.value = _snapshot.value.copy(filters = cachedFilters)
            }
            loaded = true
        }
        pullLatestDataItem()
    }

    fun updateFromCompressedBytes(gzBytes: ByteArray) {
        val jsonStr = runCatching { DataCompression.gunzip(gzBytes) }.getOrNull() ?: return
        updateFromJson(jsonStr)
    }

    fun updateFromJson(payloadJson: String) {
        val decoded = runCatching { json.decodeFromString<RelaySnapshot>(payloadJson) }.getOrNull() ?: return
        val currentFilters = _snapshot.value.filters
        val merged = if (currentFilters.updatedAtMs > decoded.filters.updatedAtMs) {
            decoded.copy(filters = currentFilters)
        } else {
            decoded
        }
        _snapshot.value = merged
        scope.launch {
            context.watchDataStore.edit {
                it[Keys.SNAPSHOT] = json.encodeToString(merged)
                it[Keys.FILTERS] = json.encodeToString(merged.filters)
            }
        }
        requestSurfaceUpdates()
    }

    fun updateFiltersFromJson(filtersJson: String) {
        val decoded = runCatching { json.decodeFromString<NotificationFilterConfig>(filtersJson) }.getOrNull() ?: return
        val current = _snapshot.value.filters
        if (decoded.updatedAtMs >= current.updatedAtMs || current.updatedAtMs == 0L) {
            _snapshot.value = _snapshot.value.copy(filters = decoded)
            scope.launch {
                context.watchDataStore.edit {
                    it[Keys.FILTERS] = filtersJson
                    it[Keys.SNAPSHOT] = json.encodeToString(_snapshot.value)
                }
            }
            requestSurfaceUpdates()
        }
    }

    fun requestSurfaceUpdates() {
        runCatching {
            ComplicationDataSourceUpdateRequester.create(
                context,
                ComponentName(context, UnreadCountComplicationService::class.java)
            ).requestUpdateAll()
            ComplicationDataSourceUpdateRequester.create(
                context,
                ComponentName(context, DeviceBatteryComplicationService::class.java)
            ).requestUpdateAll()
            ComplicationDataSourceUpdateRequester.create(
                context,
                ComponentName(context, RepeaterBatteryComplicationService::class.java)
            ).requestUpdateAll()
            TileService.getUpdater(context).requestUpdate(MeshQuickTileService::class.java)
        }
    }

    suspend fun pullLatestDataItem() {
        runCatching {
            val items = dataClient.dataItems.await()
            try {
                for (item in items) {
                    val path = item.uri.path
                    val map = DataMapItem.fromDataItem(item).dataMap
                    when (path) {
                        DataLayerPaths.DATA_SNAPSHOT -> {
                            val gz = map.getByteArray(DataLayerPaths.KEY_PAYLOAD_GZ)
                            if (gz != null) {
                                updateFromCompressedBytes(gz)
                            } else {
                                val raw = map.getString(DataLayerPaths.KEY_PAYLOAD_JSON)
                                if (!raw.isNullOrBlank()) updateFromJson(raw)
                            }
                        }
                        DataLayerPaths.DATA_FILTERS -> {
                            val raw = map.getString(DataLayerPaths.KEY_PAYLOAD_JSON)
                            if (!raw.isNullOrBlank()) updateFiltersFromJson(raw)
                        }
                    }
                }
            } finally {
                items.release()
            }
            refreshPhoneNodeStatus()
        }
    }

    suspend fun refreshPhoneNodeStatus() {
        runCatching {
            val cap = capabilityClient.getCapability(
                DataLayerPaths.CAPABILITY_PHONE_RELAY,
                CapabilityClient.FILTER_REACHABLE
            ).await()
            val nodes = if (cap.nodes.isNotEmpty()) cap.nodes else nodeClient.connectedNodes.await().toSet()
            _phoneConnected.value = nodes.isNotEmpty()
        }
    }

    fun requestSyncNow() = sendCommand(DataLayerPaths.CMD_SYNC_NOW, "")
    fun reconnectBle() = sendCommand(DataLayerPaths.CMD_RECONNECT_BLE, "")
    fun sendAdvert(flood: Boolean) = sendCommand(DataLayerPaths.CMD_SEND_ADVERT, if (flood) "flood" else "zero")
    fun markConversationRead(convId: String) {
        val snap = _snapshot.value
        val updatedMsgs = snap.messages.map {
            if (it.conversationId == convId && !it.isRead) it.copy(isRead = true) else it
        }
        val nextUnread = updatedMsgs.count { !it.isOutgoing && !it.isRead }
        _snapshot.value = snap.copy(messages = updatedMsgs, unreadCount = nextUnread)
        requestSurfaceUpdates()
        sendCommand(DataLayerPaths.CMD_MARK_READ, convId)
    }

    fun markAllRead() {
        val snap = _snapshot.value
        val updatedMsgs = snap.messages.map { if (!it.isRead) it.copy(isRead = true) else it }
        _snapshot.value = snap.copy(messages = updatedMsgs, unreadCount = 0)
        requestSurfaceUpdates()
        sendCommand(DataLayerPaths.CMD_MARK_READ, "__ALL__")
    }
    fun toggleConversationMute(convId: String) {
        val current = _snapshot.value.filters
        val nextSet = current.mutedConversationIds.toMutableSet()
        if (!nextSet.add(convId)) nextSet.remove(convId)
        updateFilters(current.copy(mutedConversationIds = nextSet))
    }

    fun pinRepeater(pubKeyHex: String) = sendCommand(DataLayerPaths.CMD_PIN_REPEATER, pubKeyHex)

    fun requestRepeaterStatus(pubKeyHex: String) {
        setLocalRepeaterPending(pubKeyHex, "Fetching status...")
        sendCommand(DataLayerPaths.CMD_REPEATER_STATUS, pubKeyHex)
    }

    fun requestRepeaterNeighbours(pubKeyHex: String) {
        setLocalRepeaterPending(pubKeyHex, "Fetching neighbors...")
        sendCommand(DataLayerPaths.CMD_REPEATER_NEIGHBOURS, pubKeyHex)
    }

    fun setTxPower(dbm: Int) = sendCommand(DataLayerPaths.CMD_SET_TX_POWER, dbm.toString())

    fun sendDirectMessage(pubKeyHex: String, text: String) {
        val body = buildJsonObject {
            put("pubKeyHex", pubKeyHex)
            put("text", text)
        }.toString()
        sendCommand(DataLayerPaths.CMD_SEND_DM, body)
    }

    fun sendChannelMessage(channelIdx: Int, text: String) {
        val body = buildJsonObject {
            put("channelIdx", channelIdx)
            put("text", text)
        }.toString()
        sendCommand(DataLayerPaths.CMD_SEND_CHANNEL, body)
    }

    fun loginRepeater(pubKeyHex: String, password: String? = null) {
        setLocalRepeaterPending(pubKeyHex, "Logging in...")
        val body = buildJsonObject {
            put("pubKeyHex", pubKeyHex)
            if (!password.isNullOrBlank()) put("password", password)
        }.toString()
        sendCommand(DataLayerPaths.CMD_REPEATER_LOGIN, body)
    }

    fun sendRepeaterCli(pubKeyHex: String, command: String) {
        setLocalRepeaterPending(pubKeyHex, "Running '$command'...")
        val body = buildJsonObject {
            put("pubKeyHex", pubKeyHex)
            put("command", command)
        }.toString()
        sendCommand(DataLayerPaths.CMD_REPEATER_CLI, body)
    }

    fun updateFilters(filters: NotificationFilterConfig) {
        val stamped = filters.copy(updatedAtMs = System.currentTimeMillis())
        _snapshot.value = _snapshot.value.copy(filters = stamped)
        val encodedFilters = json.encodeToString(stamped)
        scope.launch {
            context.watchDataStore.edit {
                it[Keys.FILTERS] = encodedFilters
                it[Keys.SNAPSHOT] = json.encodeToString(_snapshot.value)
            }
        }
        sendCommand(DataLayerPaths.CMD_UPDATE_FILTERS, encodedFilters)
        requestSurfaceUpdates()
    }

    private fun setLocalRepeaterPending(pubKeyHex: String, label: String) {
        _snapshot.value = _snapshot.value.copy(
            repeaters = _snapshot.value.repeaters.map {
                if (it.publicKeyHex.equals(pubKeyHex, ignoreCase = true)) {
                    it.copy(pendingAction = label, lastActionFeedback = null)
                } else it
            }
        )
    }

    private fun sendCommand(path: String, payload: String) {
        scope.launch {
            runCatching {
                val cap = capabilityClient.getCapability(
                    DataLayerPaths.CAPABILITY_PHONE_RELAY,
                    CapabilityClient.FILTER_REACHABLE
                ).await()
                val targets = if (cap.nodes.isNotEmpty()) cap.nodes.toList() else nodeClient.connectedNodes.await()
                _phoneConnected.value = targets.isNotEmpty()
                val bytes = payload.toByteArray(Charsets.UTF_8)
                for (node in targets) {
                    messageClient.sendMessage(node.id, path, bytes).await()
                }
            }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: WatchRepository? = null

        fun getInstance(context: Context): WatchRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: WatchRepository(context.applicationContext).also { INSTANCE = it }
            }
    }
}
