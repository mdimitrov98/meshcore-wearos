package com.meshcore.relay.datalayer

import android.content.Context
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.meshcore.relay.data.RelayRepository
import com.meshcore.relay.model.MeshMessage
import com.meshcore.relay.model.NodeType
import com.meshcore.relay.model.NotificationFilterConfig
import com.meshcore.relay.model.RelaySnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WearRelayBridge(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataClient by lazy { Wearable.getDataClient(context) }
    private val messageClient by lazy { Wearable.getMessageClient(context) }
    private val capabilityClient by lazy { Wearable.getCapabilityClient(context) }
    private val nodeClient by lazy { Wearable.getNodeClient(context) }
    private val repo by lazy { RelayRepository.getInstance(context) }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _connectedWatchName = MutableStateFlow<String?>(null)
    val connectedWatchName: StateFlow<String?> = _connectedWatchName.asStateFlow()

    private var syncDebounceJob: Job? = null

    fun refreshWatchConnection() {
        scope.launch {
            runCatching {
                val capInfo = capabilityClient.getCapability(
                    DataLayerPaths.CAPABILITY_WATCH_APP,
                    CapabilityClient.FILTER_REACHABLE
                ).await()
                val node = capInfo.nodes.firstOrNull { it.isNearby }
                    ?: capInfo.nodes.firstOrNull()
                    ?: nodeClient.connectedNodes.await().firstOrNull()
                _connectedWatchName.value = node?.displayName
            }
        }
    }

    fun scheduleSnapshotSync(snapshot: RelaySnapshot, immediate: Boolean = false) {
        syncDebounceJob?.cancel()
        syncDebounceJob = scope.launch {
            if (!immediate) delay(250L)
            pushSnapshotNow(snapshot, alsoDirectMessage = immediate)
        }
    }

    suspend fun pushSnapshotNow(
        snapshot: RelaySnapshot,
        alsoDirectMessage: Boolean = false,
        targetNodeId: String? = null
    ) {
        val gzBytes = buildCompressedSnapshot(snapshot)

        runCatching {
            val req = PutDataMapRequest.create(DataLayerPaths.DATA_SNAPSHOT).apply {
                dataMap.putByteArray(DataLayerPaths.KEY_PAYLOAD_GZ, gzBytes)
                dataMap.putLong(DataLayerPaths.KEY_UPDATED_AT, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(req).await()
        }.onFailure { err ->
            repo.log("Watch DataClient sync error: ${err.message}")
        }

        if (alsoDirectMessage || targetNodeId != null) {
            if (targetNodeId != null) {
                runCatching {
                    messageClient.sendMessage(targetNodeId, DataLayerPaths.EVENT_SNAPSHOT_SYNC, gzBytes).await()
                }.onFailure { err ->
                    repo.log("Watch direct sync error: ${err.message}")
                }
            } else {
                sendToWatchNodes(DataLayerPaths.EVENT_SNAPSHOT_SYNC, gzBytes)
            }
        }
        refreshWatchConnection()
    }

    fun pushFiltersSync(filters: NotificationFilterConfig, targetNodeIdToSkip: String? = null) {
        scope.launch {
            val jsonStr = json.encodeToString(filters)
            val bytes = jsonStr.toByteArray(Charsets.UTF_8)
            runCatching {
                val req = PutDataMapRequest.create(DataLayerPaths.DATA_FILTERS).apply {
                    dataMap.putString(DataLayerPaths.KEY_PAYLOAD_JSON, jsonStr)
                    dataMap.putLong(DataLayerPaths.KEY_UPDATED_AT, filters.updatedAtMs)
                }.asPutDataRequest().setUrgent()
                dataClient.putDataItem(req).await()
            }.onFailure { err ->
                repo.log("Watch filter DataClient sync error: ${err.message}")
            }
            runCatching {
                val nodes = nodeClient.connectedNodes.await()
                for (node in nodes) {
                    if (node.id != targetNodeIdToSkip) {
                        messageClient.sendMessage(node.id, DataLayerPaths.EVENT_FILTERS_SYNC, bytes).await()
                    }
                }
            }
        }
    }

    private fun buildCompressedSnapshot(snapshot: RelaySnapshot): ByteArray {
        val recentMsgs = snapshot.messages.take(60)
        val msgPrefixes = recentMsgs.mapNotNull {
            if (it.conversationId.startsWith("dm:")) it.conversationId.removePrefix("dm:").lowercase() else null
        }.toSet()

        // Include both on-radio contacts and phone-offloaded contacts so offloaded DMs/rooms
        // remain visible and messageable on the watch while keeping radio storage clean.
        val allKnownContacts = (
            snapshot.contacts.map { it.copy(isOffloaded = false) } +
                repo.offloadedContacts.value.map { it.copy(isOffloaded = true) }
            ).distinctBy { it.publicKeyHex.lowercase() }

        val essentialContacts = allKnownContacts.filter { c ->
            c.isFavorite ||
                c.publicKeyHex.lowercase() in snapshot.favoriteContactKeys.map { it.lowercase() }.toSet() ||
                c.nodeType == NodeType.ROOM ||
                c.prefixHex.lowercase() in msgPrefixes
        }
        val extraChats = allKnownContacts
            .filter { (it.nodeType == NodeType.CHAT || it.nodeType == NodeType.ROOM) && it !in essentialContacts }
            .sortedByDescending { it.lastAdvertSec }
            .take(60)

        val prioritizedRepeaters = snapshot.repeaters
            .sortedWith(
                compareByDescending<com.meshcore.relay.model.RepeaterState> { it.isPinned || it.isFavorite }
                    .thenByDescending { !it.isOffloaded }
                    .thenByDescending { it.hasLoggedInBefore || it.hasSavedPassword }
                    .thenByDescending { it.lastAdvertSec }
            )
            .take(80)
            .map { r -> r.copy(lastCliOutput = r.lastCliOutput.takeLast(400)) }

        val compact = snapshot.copy(
            contacts = (essentialContacts + extraChats)
                .distinctBy { it.publicKeyHex.lowercase() }
                .take(120)
                .map { it.copy(outPathHex = "") },
            messages = recentMsgs,
            repeaters = prioritizedRepeaters
        )
        val payloadJson = json.encodeToString(compact)
        return DataCompression.gzip(payloadJson)
    }

    fun sendNewMessageEvent(message: MeshMessage) {
        scope.launch {
            val bytes = json.encodeToString(message).toByteArray(Charsets.UTF_8)
            sendToWatchNodes(DataLayerPaths.EVENT_NEW_MESSAGE, bytes)
        }
    }

    fun sendConnectionAlert(title: String, body: String) {
        scope.launch {
            val bytes = "$title\n$body".toByteArray(Charsets.UTF_8)
            sendToWatchNodes(DataLayerPaths.EVENT_CONNECTION_ALERT, bytes)
        }
    }

    private suspend fun sendToWatchNodes(path: String, bytes: ByteArray) {
        runCatching {
            val nodes = nodeClient.connectedNodes.await()
            for (node in nodes) {
                messageClient.sendMessage(node.id, path, bytes).await()
            }
        }
    }
}
