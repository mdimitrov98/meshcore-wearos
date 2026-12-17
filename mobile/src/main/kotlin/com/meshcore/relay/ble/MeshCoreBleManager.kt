package com.meshcore.relay.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import com.meshcore.relay.data.RelayRepository
import com.meshcore.relay.model.ConversationType
import com.meshcore.relay.model.MeshChannel
import com.meshcore.relay.model.MeshContact
import com.meshcore.relay.model.MeshMessage
import com.meshcore.relay.model.NodeOffloadPlanner
import com.meshcore.relay.model.NodeType
import com.meshcore.relay.model.RepeaterNeighbour
import com.meshcore.relay.notify.NotificationFilterEngine
import com.meshcore.relay.protocol.MeshCoreCodec
import com.meshcore.relay.protocol.MeshCoreCodec.toHex
import com.meshcore.relay.protocol.MeshCoreConstants
import com.meshcore.relay.protocol.MeshCoreFrame
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class ScannedMeshDevice(
    val name: String,
    val address: String,
    val rssi: Int
)

class MeshCoreBleManager(
    private val context: Context,
    private val repo: RelayRepository,
    private val filterEngine: NotificationFilterEngine,
    private val onStateChangedForWatch: (immediate: Boolean) -> Unit,
    private val onNewMessageForWatch: (MeshMessage) -> Unit,
    private val onConnectionAlertForWatch: (String, String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
    private val bluetoothAdapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val commandMutex = Mutex()
    private var gatt: BluetoothGatt? = null
    private var rxChar: BluetoothGattCharacteristic? = null
    private var txChar: BluetoothGattCharacteristic? = null

    private var writeDeferred: CompletableDeferred<Boolean>? = null
    private var responseWaiter: Pair<(MeshCoreFrame) -> Boolean, CompletableDeferred<MeshCoreFrame>>? = null

    private val pendingContacts = mutableListOf<MeshContact>()
    private val pendingChannels = mutableListOf<MeshChannel>()
    private val pendingBinaryTags = ConcurrentHashMap<Long, String>() // tag -> repeaterPubKeyHex
    private val repeaterTimeoutJobs = ConcurrentHashMap<String, Job>()

    private var userPaused = false
    private var reconnectJob: Job? = null
    private var keepaliveJob: Job? = null
    private var disconnectAlertJob: Job? = null
    private var scanJob: Job? = null
    private var activeScanCallback: ScanCallback? = null

    private val _scannedDevices = MutableStateFlow<List<ScannedMeshDevice>>(emptyList())
    val scannedDevices: StateFlow<List<ScannedMeshDevice>> = _scannedDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val offloadInProgress = AtomicBoolean(false)
    private val _offloadProgress = MutableStateFlow<String?>(null)
    val offloadProgress: StateFlow<String?> = _offloadProgress.asStateFlow()

    @SuppressLint("MissingPermission")
    fun startScan(durationMs: Long = 10_000L) {
        val scanner = bluetoothAdapter?.bluetoothLeScanner ?: run {
            repo.log("BLE scanner unavailable (Bluetooth off?)")
            return
        }
        stopScan()
        _scannedDevices.value = emptyList()
        _isScanning.value = true
        repo.log("Scanning for MeshCore BLE devices...")

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device ?: return
                val name = result.scanRecord?.deviceName ?: device.name ?: return
                val uuids = result.scanRecord?.serviceUuids?.map { it.uuid.toString().uppercase() }.orEmpty()
                val matchesUuid = uuids.contains(MeshCoreConstants.BLE_SERVICE_UUID)
                val matchesName = name.contains("MeshCore", ignoreCase = true)
                if (!matchesUuid && !matchesName) return

                val entry = ScannedMeshDevice(name = name, address = device.address, rssi = result.rssi)
                val current = _scannedDevices.value.toMutableList()
                val idx = current.indexOfFirst { it.address == entry.address }
                if (idx >= 0) current[idx] = entry else current.add(entry)
                _scannedDevices.value = current.sortedByDescending { it.rssi }
            }

            override fun onScanFailed(errorCode: Int) {
                repo.log("BLE scan failed: code=$errorCode")
                _isScanning.value = false
            }
        }
        activeScanCallback = callback

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        runCatching {
            scanner.startScan(emptyList<ScanFilter>(), settings, callback)
        }.onFailure {
            repo.log("Scan error: ${it.message}")
            _isScanning.value = false
        }

        scanJob = scope.launch {
            delay(durationMs)
            stopScan()
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        val cb = activeScanCallback ?: return
        activeScanCallback = null
        runCatching { bluetoothAdapter?.bluetoothLeScanner?.stopScan(cb) }
        _isScanning.value = false
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String) {
        if (address.isBlank()) return
        userPaused = false
        reconnectJob?.cancel()
        val adapter = bluetoothAdapter ?: run {
            repo.updateDevice { it.copy(bleConnected = false, bleConnecting = false, lastError = "Bluetooth adapter off") }
            return
        }
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: run {
            repo.updateDevice { it.copy(bleConnected = false, bleConnecting = false, lastError = "Invalid BLE address") }
            return
        }

        disconnectInternal(notifyAlert = false)
        repo.updateDevice { it.copy(bleConnecting = true, lastError = null, deviceAddress = address) }
        repo.log("Connecting BLE to $address...")
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun pauseAndDisconnect() {
        userPaused = true
        reconnectJob?.cancel()
        keepaliveJob?.cancel()
        disconnectAlertJob?.cancel()
        disconnectAlertJob = null
        disconnectInternal(notifyAlert = false)
        repo.log("Relay paused by user (BLE disconnected)")
        onStateChangedForWatch(true)
    }

    @SuppressLint("MissingPermission")
    private fun disconnectInternal(notifyAlert: Boolean) {
        keepaliveJob?.cancel()
        rxChar = null
        txChar = null
        writeDeferred?.complete(false)
        responseWaiter?.second?.cancel()
        responseWaiter = null
        runCatching {
            gatt?.disconnect()
            gatt?.close()
        }
        gatt = null
        val wasConnected = repo.snapshot.value.device.bleConnected
        repo.updateDevice {
            it.copy(bleConnected = false, bleConnecting = false)
        }
        if (notifyAlert && wasConnected && !userPaused) {
            scheduleDisconnectAlertIfEnabled()
        }
        onStateChangedForWatch(false)
    }

    private fun scheduleDisconnectAlertIfEnabled() {
        val filters = repo.snapshot.value.filters
        if (filters.muteDisconnectAlerts) return
        val delaySec = filters.disconnectAlertDelaySeconds.coerceAtLeast(0)
        disconnectAlertJob?.cancel()
        if (delaySec == 0) {
            onConnectionAlertForWatch(
                "MeshCore Disconnected",
                "Radio link lost — auto-reconnecting..."
            )
            return
        }
        disconnectAlertJob = scope.launch {
            delay(delaySec * 1000L)
            if (!userPaused && !repo.snapshot.value.device.bleConnected && !repo.snapshot.value.filters.muteDisconnectAlerts) {
                val label = when {
                    delaySec >= 60 && delaySec % 60 == 0 -> "${delaySec / 60}m"
                    else -> "${delaySec}s"
                }
                onConnectionAlertForWatch(
                    "MeshCore Disconnected",
                    "Radio offline for $label — auto-reconnecting..."
                )
            }
        }
    }

    private fun scheduleReconnect(reason: String) {
        if (userPaused) return
        val address = repo.pairedAddress.value
        if (address.isBlank()) return
        if (reconnectJob?.isActive == true) return

        reconnectJob = scope.launch {
            val delays = longArrayOf(2000L, 4000L, 8000L, 15_000L, 30_000L)
            var attempt = 0
            while (!userPaused && repo.pairedAddress.value.isNotBlank()) {
                val waitMs = delays[minOf(attempt, delays.lastIndex)]
                repo.log("BLE reconnect in ${waitMs / 1000}s ($reason)")
                delay(waitMs)
                if (userPaused) break
                if (repo.snapshot.value.device.bleConnected) break
                connect(repo.pairedAddress.value)
                delay(10_000L)
                if (repo.snapshot.value.device.bleConnected) break
                attempt++
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                repo.log("GATT connected, requesting MTU 512...")
                gatt.requestMtu(512)
            } else {
                repo.log("GATT disconnected (status=$status, state=$newState)")
                disconnectInternal(notifyAlert = true)
                scheduleReconnect("status=$status")
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            repo.log("MTU=$mtu (status=$status), discovering services...")
            gatt.discoverServices()
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                repo.log("Service discovery failed: $status")
                disconnectInternal(notifyAlert = false)
                scheduleReconnect("discovery_failed")
                return
            }
            val service = gatt.getService(UUID.fromString(MeshCoreConstants.BLE_SERVICE_UUID))
            rxChar = service?.getCharacteristic(UUID.fromString(MeshCoreConstants.BLE_CHAR_RX_UUID))
            txChar = service?.getCharacteristic(UUID.fromString(MeshCoreConstants.BLE_CHAR_TX_UUID))
            val tx = txChar
            if (rxChar == null || tx == null) {
                repo.log("MeshCore UART service/characteristics missing!")
                disconnectInternal(notifyAlert = false)
                scheduleReconnect("missing_uart")
                return
            }
            gatt.setCharacteristicNotification(tx, true)
            val cccd = tx.getDescriptor(UUID.fromString(MeshCoreConstants.BLE_CCCD_UUID))
            if (cccd != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(cccd)
                }
            } else {
                onTransportReady()
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                onTransportReady()
            } else {
                repo.log("CCCD write failed: $status")
                scheduleReconnect("cccd_failed")
            }
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            writeDeferred?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        @Suppress("DEPRECATION")
        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                handleIncomingBytes(characteristic.value ?: return)
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleIncomingBytes(value)
        }
    }

    private fun onTransportReady() {
        disconnectAlertJob?.cancel()
        disconnectAlertJob = null
        repo.updateDevice {
            it.copy(bleConnected = true, bleConnecting = false, lastError = null, lastUpdatedMs = System.currentTimeMillis())
        }
        repo.log("BLE UART ready — running MeshCore handshake...")
        scope.launch {
            performInitialSync()
            startKeepaliveLoop()
        }
    }

    private fun startKeepaliveLoop() {
        keepaliveJob?.cancel()
        keepaliveJob = scope.launch {
            while (repo.snapshot.value.device.bleConnected && !userPaused) {
                delay(90_000L)
                if (!repo.snapshot.value.device.bleConnected) break
                refreshTelemetry()
            }
        }
    }

    suspend fun performInitialSync() {
        sendCommandAndAwait(MeshCoreCodec.buildDeviceQuery()) {
            it is MeshCoreFrame.DeviceInfo || it is MeshCoreFrame.Err
        }
        sendCommandAndAwait(MeshCoreCodec.buildAppStart("MeshCoreRelay")) {
            it is MeshCoreFrame.SelfInfo || it is MeshCoreFrame.Err
        }
        sendCommandAndAwait(MeshCoreCodec.buildSetDeviceTime(System.currentTimeMillis() / 1000L)) {
            it is MeshCoreFrame.Ok || it is MeshCoreFrame.Err
        }
        refreshTelemetry()
        syncContacts()
        onStateChangedForWatch(true)
        syncChannels()
        drainQueuedMessages()
        onStateChangedForWatch(true)
    }

    suspend fun refreshTelemetry() {
        sendCommandAndAwait(MeshCoreCodec.buildGetBatteryAndStorage()) {
            it is MeshCoreFrame.BattAndStorage || it is MeshCoreFrame.Err
        }
        sendCommandAndAwait(MeshCoreCodec.buildGetStats(MeshCoreConstants.StatsType.CORE)) {
            it is MeshCoreFrame.StatsCore || it is MeshCoreFrame.Err
        }
        sendCommandAndAwait(MeshCoreCodec.buildGetStats(MeshCoreConstants.StatsType.RADIO)) {
            it is MeshCoreFrame.StatsRadio || it is MeshCoreFrame.Err
        }
        onStateChangedForWatch(false)
    }

    suspend fun syncContacts() {
        pendingContacts.clear()
        sendCommandAndAwait(MeshCoreCodec.buildGetContacts(), timeoutMs = 8000L) {
            it is MeshCoreFrame.EndOfContacts || it is MeshCoreFrame.Err
        }
    }

    suspend fun syncChannels() {
        val maxCh = repo.snapshot.value.device.maxChannels.coerceIn(1, 16)
        pendingChannels.clear()
        for (idx in 0 until maxCh) {
            val res = sendCommandAndAwait(MeshCoreCodec.buildGetChannel(idx), timeoutMs = 2500L) {
                it is MeshCoreFrame.ChannelInfo || it is MeshCoreFrame.Err
            }
            if (res is MeshCoreFrame.Err) break
        }
        val valid = pendingChannels.filter { it.name.isNotBlank() || it.index == 0 }
            .map { ch ->
                if (ch.index == 0 && ch.name.isBlank()) ch.copy(name = "Public", isPublic = true) else ch
            }
        repo.setChannels(valid)
    }

    suspend fun drainQueuedMessages() {
        var safety = 0
        while (safety++ < 500) {
            val resp = sendCommandAndAwait(MeshCoreCodec.buildSyncNextMessage(), timeoutMs = 3000L) {
                it is MeshCoreFrame.ContactMsgRecv ||
                    it is MeshCoreFrame.ChannelMsgRecv ||
                    it is MeshCoreFrame.NoMoreMessages ||
                    it is MeshCoreFrame.Err
            }
            if (resp == null || resp is MeshCoreFrame.NoMoreMessages || resp is MeshCoreFrame.Err) {
                break
            }
        }
    }

    suspend fun offloadOldNodes(force: Boolean = false): Int {
        if (!offloadInProgress.compareAndSet(false, true)) return 0
        try {
            val snap = repo.snapshot.value
            if (!snap.device.bleConnected) return 0
            val candidates = NodeOffloadPlanner.selectCandidatesToOffload(
                contacts = snap.contacts,
                maxContacts = snap.device.maxContacts,
                thresholdPercent = snap.offloadSettings.nodeOffloadThresholdPercent,
                appFavoriteKeys = snap.favoriteContactKeys,
                pinnedRepeaterKey = snap.pinnedRepeaterKey,
                force = force
            )
            if (candidates.isEmpty()) return 0

            var totalRemoved = 0
            val batchRemoved = mutableListOf<MeshContact>()
            candidates.forEachIndexed { idx, c ->
                if (!repo.snapshot.value.device.bleConnected) return@forEachIndexed
                _offloadProgress.value = "Offloading ${idx + 1} / ${candidates.size}..."
                val keyBytes = runCatching { MeshCoreCodec.hexToBytes(c.publicKeyHex) }.getOrNull() ?: return@forEachIndexed
                val resp = sendCommandAndAwait(MeshCoreCodec.buildRemoveContact(keyBytes), timeoutMs = 2500L) {
                    it is MeshCoreFrame.Ok || it is MeshCoreFrame.Err
                }
                if (resp is MeshCoreFrame.Ok) {
                    totalRemoved++
                    batchRemoved.add(c)
                    if (batchRemoved.size >= 20) {
                        repo.archiveOffloadedContacts(batchRemoved.toList())
                        batchRemoved.clear()
                    }
                }
            }
            if (batchRemoved.isNotEmpty()) {
                repo.archiveOffloadedContacts(batchRemoved.toList())
                batchRemoved.clear()
            }
            if (totalRemoved > 0) {
                repo.log("Offloaded $totalRemoved nodes to phone (kept favorites)")
                onStateChangedForWatch(true)
            }
            return totalRemoved
        } finally {
            _offloadProgress.value = null
            offloadInProgress.set(false)
        }
    }

    private suspend fun pushContactFrameToRadio(contact: MeshContact): Boolean {
        if (!repo.snapshot.value.device.bleConnected) return false
        val keyBytes = runCatching { MeshCoreCodec.hexToBytes(contact.publicKeyHex) }.getOrNull() ?: return false
        val pathBytes = runCatching {
            if (contact.outPathHex.isNotBlank()) MeshCoreCodec.hexToBytes(contact.outPathHex) else ByteArray(64)
        }.getOrDefault(ByteArray(64))
        val advType = when (contact.nodeType) {
            NodeType.CHAT -> MeshCoreConstants.AdvType.CHAT
            NodeType.REPEATER -> MeshCoreConstants.AdvType.REPEATER
            NodeType.ROOM -> MeshCoreConstants.AdvType.ROOM
            NodeType.UNKNOWN -> MeshCoreConstants.AdvType.CHAT
        }
        val frame = MeshCoreCodec.buildAddUpdateContact(
            publicKey = keyBytes,
            type = advType,
            flags = contact.flags,
            outPathLen = contact.outPathLen,
            outPath = pathBytes,
            advName = contact.name,
            lastAdvertSec = contact.lastAdvertSec,
            lat = contact.lat,
            lon = contact.lon
        )
        val resp = sendCommandAndAwait(frame, timeoutMs = 4000L) {
            it is MeshCoreFrame.Ok || it is MeshCoreFrame.Err
        }
        return resp is MeshCoreFrame.Ok
    }

    private suspend fun ensureFreeSlotForRestore() {
        val snap = repo.snapshot.value
        if (snap.contacts.size < snap.device.maxContacts) return
        val victim = snap.contacts
            .filterNot {
                NodeOffloadPlanner.isProtectedFromPurge(it, snap.favoriteContactKeys, snap.pinnedRepeaterKey)
            }
            .minByOrNull { it.lastAdvertSec }
            ?: return
        val keyBytes = runCatching { MeshCoreCodec.hexToBytes(victim.publicKeyHex) }.getOrNull() ?: return
        val resp = sendCommandAndAwait(MeshCoreCodec.buildRemoveContact(keyBytes), timeoutMs = 2500L) {
            it is MeshCoreFrame.Ok || it is MeshCoreFrame.Err
        }
        if (resp is MeshCoreFrame.Ok) {
            repo.archiveOffloadedContacts(listOf(victim))
        }
    }

    /**
     * Ensures [pubKeyOrPrefixHex] is loaded in the radio's active contact table before
     * sending messages or repeater commands. If it was offloaded to phone storage,
     * transparently pushes it back onto the radio (freeing 1 non-favorite slot if needed).
     */
    suspend fun ensureContactOnRadio(pubKeyOrPrefixHex: String): MeshContact? {
        val snap = repo.snapshot.value
        val onRadio = snap.contacts.firstOrNull {
            it.publicKeyHex.equals(pubKeyOrPrefixHex, ignoreCase = true) ||
                it.publicKeyHex.startsWith(pubKeyOrPrefixHex, ignoreCase = true)
        }
        if (onRadio != null) return onRadio

        val offloaded = repo.offloadedContacts.value.firstOrNull {
            it.publicKeyHex.equals(pubKeyOrPrefixHex, ignoreCase = true) ||
                it.publicKeyHex.startsWith(pubKeyOrPrefixHex, ignoreCase = true)
        } ?: return null

        if (!snap.device.bleConnected) return offloaded
        ensureFreeSlotForRestore()
        if (pushContactFrameToRadio(offloaded)) {
            repo.promoteRestoredContact(offloaded)
            repo.log("Loaded offloaded contact ${offloaded.name} onto radio for messaging")
            onStateChangedForWatch(true)
        }
        return offloaded
    }

    suspend fun restoreOffloadedContact(contact: MeshContact): Boolean {
        if (!repo.snapshot.value.device.bleConnected) return false
        ensureFreeSlotForRestore()
        if (pushContactFrameToRadio(contact)) {
            repo.promoteRestoredContact(contact)
            onStateChangedForWatch(true)
            repo.log("Restored ${contact.name} back to radio")
            return true
        }
        return false
    }

    suspend fun syncContactFavoriteFlag(contact: MeshContact, favorite: Boolean): Boolean {
        if (!repo.snapshot.value.device.bleConnected) return false
        val keyBytes = runCatching { MeshCoreCodec.hexToBytes(contact.publicKeyHex) }.getOrNull() ?: return false
        val pathBytes = runCatching {
            if (contact.outPathHex.isNotBlank()) MeshCoreCodec.hexToBytes(contact.outPathHex) else ByteArray(64)
        }.getOrDefault(ByteArray(64))
        val advType = when (contact.nodeType) {
            NodeType.CHAT -> MeshCoreConstants.AdvType.CHAT
            NodeType.REPEATER -> MeshCoreConstants.AdvType.REPEATER
            NodeType.ROOM -> MeshCoreConstants.AdvType.ROOM
            NodeType.UNKNOWN -> MeshCoreConstants.AdvType.CHAT
        }
        val newFlags = if (favorite) {
            contact.flags or MeshCoreConstants.ContactFlags.FAVOURITE
        } else {
            contact.flags and MeshCoreConstants.ContactFlags.FAVOURITE.inv()
        }
        val frame = MeshCoreCodec.buildAddUpdateContact(
            publicKey = keyBytes,
            type = advType,
            flags = newFlags,
            outPathLen = contact.outPathLen,
            outPath = pathBytes,
            advName = contact.name,
            lastAdvertSec = contact.lastAdvertSec,
            lat = contact.lat,
            lon = contact.lon
        )
        val resp = sendCommandAndAwait(frame, timeoutMs = 4000L) {
            it is MeshCoreFrame.Ok || it is MeshCoreFrame.Err
        }
        return resp is MeshCoreFrame.Ok
    }

    suspend fun sendDirectMessage(contactPubKeyHex: String, text: String): Boolean {
        val contact = ensureContactOnRadio(contactPubKeyHex)
        val resolvedPubKey = contact?.publicKeyHex ?: contactPubKeyHex
        val pubBytes = runCatching { MeshCoreCodec.hexToBytes(resolvedPubKey) }.getOrNull() ?: return false
        val ts = System.currentTimeMillis() / 1000L
        val chunks = chunkMessage(text)
        var allOk = true
        for (chunk in chunks) {
            val frame = MeshCoreCodec.buildSendTxtMsg(
                txtType = MeshCoreConstants.TxtType.PLAIN,
                attempt = 0,
                timestampSec = ts,
                pubKeyBytes = pubBytes,
                text = chunk
            )
            val resp = sendCommandAndAwait(frame, timeoutMs = 5000L) {
                it is MeshCoreFrame.Sent || it is MeshCoreFrame.Err
            }
            if (resp is MeshCoreFrame.Sent) {
                val convType = if (contact?.nodeType == NodeType.ROOM) ConversationType.ROOM else ConversationType.DM
                val title = contact?.name?.ifBlank { contact.prefixHex } ?: contactPubKeyHex.take(12)
                repo.addOrUpdateMessage(
                    MeshMessage(
                        id = "out_${ts}_${chunk.hashCode()}",
                        conversationId = "dm:${resolvedPubKey.take(12).lowercase()}",
                        conversationTitle = title,
                        conversationType = convType,
                        senderName = repo.snapshot.value.device.selfName.ifBlank { "Me" },
                        text = chunk,
                        timestampSec = ts,
                        isOutgoing = true,
                        expectedAckCrc = resp.expectedAckCrc,
                        isRead = true
                    )
                )
            } else {
                allOk = false
            }
        }
        onStateChangedForWatch(true)
        return allOk
    }

    suspend fun sendChannelMessage(channelIdx: Int, text: String): Boolean {
        val channel = repo.snapshot.value.channels.firstOrNull { it.index == channelIdx }
        val ts = System.currentTimeMillis() / 1000L
        val chunks = chunkMessage(text)
        var allOk = true
        for (chunk in chunks) {
            val frame = MeshCoreCodec.buildSendChannelTxtMsg(channelIdx, ts, chunk)
            val resp = sendCommandAndAwait(frame, timeoutMs = 5000L) {
                it is MeshCoreFrame.Ok || it is MeshCoreFrame.Sent || it is MeshCoreFrame.Err
            }
            if (resp is MeshCoreFrame.Ok || resp is MeshCoreFrame.Sent) {
                repo.addOrUpdateMessage(
                    MeshMessage(
                        id = "ch_${channelIdx}_${ts}_${chunk.hashCode()}",
                        conversationId = "ch:$channelIdx",
                        conversationTitle = channel?.name ?: "Channel $channelIdx",
                        conversationType = ConversationType.CHANNEL,
                        senderName = repo.snapshot.value.device.selfName.ifBlank { "Me" },
                        text = chunk,
                        timestampSec = ts,
                        isOutgoing = true,
                        isAcked = true,
                        isRead = true
                    )
                )
            } else {
                allOk = false
            }
        }
        onStateChangedForWatch(true)
        return allOk
    }

    suspend fun sendSelfAdvert(flood: Boolean): Boolean {
        val resp = sendCommandAndAwait(MeshCoreCodec.buildSendSelfAdvert(flood)) {
            it is MeshCoreFrame.Ok || it is MeshCoreFrame.Sent || it is MeshCoreFrame.Err
        }
        repo.log("Sent ${if (flood) "flood" else "zero-hop"} advert -> $resp")
        return resp != null && resp !is MeshCoreFrame.Err
    }

    suspend fun setTxPower(dbm: Int): Boolean {
        val resp = sendCommandAndAwait(MeshCoreCodec.buildSetTxPower(dbm)) {
            it is MeshCoreFrame.Ok || it is MeshCoreFrame.Err
        }
        if (resp is MeshCoreFrame.Ok) {
            repo.updateDevice { it.copy(txPowerDbm = dbm) }
            onStateChangedForWatch(true)
            return true
        }
        return false
    }

    private fun startRepeaterWatchdog(pubKeyHex: String, actionLabel: String, timeoutMs: Long = 12_000L) {
        val prefix = pubKeyHex.take(12).lowercase()
        repeaterTimeoutJobs.remove(prefix)?.cancel()
        repo.setRepeaterPendingAction(pubKeyHex, actionLabel)
        onStateChangedForWatch(true)
        repeaterTimeoutJobs[prefix] = scope.launch {
            delay(timeoutMs)
            val current = repo.snapshot.value.repeaters.firstOrNull {
                it.publicKeyHex.startsWith(prefix, ignoreCase = true)
            }
            if (current?.pendingAction == actionLabel) {
                repo.setRepeaterPendingAction(pubKeyHex, null, "✗ Timeout waiting for reply")
                onStateChangedForWatch(true)
            }
        }
    }

    private fun clearRepeaterWatchdog(prefixHex: String) {
        repeaterTimeoutJobs.remove(prefixHex.take(12).lowercase())?.cancel()
    }

    suspend fun loginRepeater(pubKeyHex: String, passwordOverride: String? = null): Boolean {
        ensureContactOnRadio(pubKeyHex)
        val pwd = passwordOverride ?: repo.getRepeaterPassword(pubKeyHex)
        if (!passwordOverride.isNullOrBlank()) {
            repo.saveRepeaterPassword(pubKeyHex, passwordOverride)
        }
        val keyBytes = runCatching { MeshCoreCodec.hexToBytes(pubKeyHex) }.getOrNull() ?: return false
        startRepeaterWatchdog(pubKeyHex, "Logging in...")
        val resp = sendCommandAndAwait(MeshCoreCodec.buildSendLogin(keyBytes, pwd), timeoutMs = 5000L) {
            it is MeshCoreFrame.Sent || it is MeshCoreFrame.Ok || it is MeshCoreFrame.Err
        }
        repo.log("Login sent to ${pubKeyHex.take(8)} -> $resp")
        if (resp == null || resp is MeshCoreFrame.Err) {
            clearRepeaterWatchdog(pubKeyHex)
            repo.setRepeaterPendingAction(pubKeyHex, null, "✗ Radio rejected login")
            onStateChangedForWatch(true)
            return false
        }
        return true
    }

    suspend fun requestRepeaterStatus(pubKeyHex: String): Boolean {
        ensureContactOnRadio(pubKeyHex)
        val keyBytes = runCatching { MeshCoreCodec.hexToBytes(pubKeyHex) }.getOrNull() ?: return false
        startRepeaterWatchdog(pubKeyHex, "Fetching status...")
        val resp = sendCommandAndAwait(MeshCoreCodec.buildSendStatusReq(keyBytes), timeoutMs = 5000L) {
            it is MeshCoreFrame.Sent || it is MeshCoreFrame.Err
        }
        repo.log("Status req sent to ${pubKeyHex.take(8)} -> $resp")
        if (resp !is MeshCoreFrame.Sent) {
            clearRepeaterWatchdog(pubKeyHex)
            repo.setRepeaterPendingAction(pubKeyHex, null, "✗ Status send failed (login first?)")
            onStateChangedForWatch(true)
            return false
        }
        return true
    }

    suspend fun requestRepeaterNeighbours(pubKeyHex: String): Boolean {
        ensureContactOnRadio(pubKeyHex)
        val keyBytes = runCatching { MeshCoreCodec.hexToBytes(pubKeyHex) }.getOrNull() ?: return false
        startRepeaterWatchdog(pubKeyHex, "Fetching neighbors...")
        val resp = sendCommandAndAwait(MeshCoreCodec.buildGetNeighboursBinaryReq(keyBytes), timeoutMs = 5000L) {
            it is MeshCoreFrame.Sent || it is MeshCoreFrame.Err
        }
        if (resp is MeshCoreFrame.Sent) {
            pendingBinaryTags[resp.expectedAckCrc] = pubKeyHex
            repo.log("Neighbours binary req sent (tag=${resp.expectedAckCrc})")
            return true
        }
        clearRepeaterWatchdog(pubKeyHex)
        repo.setRepeaterPendingAction(pubKeyHex, null, "✗ Neighbors request failed")
        onStateChangedForWatch(true)
        return false
    }

    suspend fun sendRepeaterCli(pubKeyHex: String, command: String): Boolean {
        ensureContactOnRadio(pubKeyHex)
        val keyBytes = runCatching { MeshCoreCodec.hexToBytes(pubKeyHex) }.getOrNull() ?: return false
        startRepeaterWatchdog(pubKeyHex, "Running '$command'...")
        val frame = MeshCoreCodec.buildSendTxtMsg(
            txtType = MeshCoreConstants.TxtType.CLI_DATA,
            attempt = 0,
            timestampSec = System.currentTimeMillis() / 1000L,
            pubKeyBytes = keyBytes,
            text = command.trim()
        )
        val resp = sendCommandAndAwait(frame, timeoutMs = 5000L) {
            it is MeshCoreFrame.Sent || it is MeshCoreFrame.Err
        }
        repo.appendRepeaterCliOutput(pubKeyHex.take(12), "> $command")
        if (resp !is MeshCoreFrame.Sent) {
            clearRepeaterWatchdog(pubKeyHex)
            repo.setRepeaterPendingAction(pubKeyHex, null, "✗ CLI send failed")
            onStateChangedForWatch(true)
            return false
        }
        return true
    }

    @SuppressLint("MissingPermission")
    private suspend fun sendCommandAndAwait(
        bytes: ByteArray,
        timeoutMs: Long = 5000L,
        matcher: (MeshCoreFrame) -> Boolean
    ): MeshCoreFrame? = commandMutex.withLock {
        val currentGatt = gatt ?: return null
        val rx = rxChar ?: return null

        val waiter = CompletableDeferred<MeshCoreFrame>()
        responseWaiter = matcher to waiter

        val writeDone = CompletableDeferred<Boolean>()
        writeDeferred = writeDone

        val initiated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            currentGatt.writeCharacteristic(rx, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            rx.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            rx.value = bytes
            @Suppress("DEPRECATION")
            currentGatt.writeCharacteristic(rx)
        }

        if (!initiated) {
            responseWaiter = null
            writeDeferred = null
            return null
        }

        withTimeoutOrNull(2500L) { writeDone.await() }
        val result = withTimeoutOrNull(timeoutMs) { waiter.await() }
        responseWaiter = null
        return result
    }

    private fun handleIncomingBytes(bytes: ByteArray) {
        val frame = MeshCoreCodec.decode(bytes)
        when (frame) {
            is MeshCoreFrame.DeviceInfo -> {
                repo.updateDevice {
                    it.copy(
                        firmwareModel = frame.model,
                        firmwareVersion = frame.version.ifBlank { frame.fwBuildDate },
                        maxContacts = frame.maxContacts.coerceAtLeast(10),
                        maxChannels = frame.maxChannels.coerceIn(1, 32),
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
            }
            is MeshCoreFrame.SelfInfo -> {
                repo.updateDevice {
                    it.copy(
                        selfName = frame.name,
                        selfPubKeyHex = frame.publicKey.toHex(),
                        txPowerDbm = frame.txPower,
                        maxTxPowerDbm = frame.maxTxPower,
                        radioFreqMhz = frame.radioFreqKhz / 1000.0,
                        radioBwKhz = frame.radioBwHz / 1000.0,
                        radioSf = frame.radioSf,
                        radioCr = frame.radioCr,
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
            }
            is MeshCoreFrame.BattAndStorage -> {
                repo.updateDevice {
                    it.copy(
                        batteryMv = frame.batteryMv,
                        batteryPercent = MeshCoreCodec.estimateLiIonPercent(frame.batteryMv),
                        usedStorageKb = frame.usedStorageKb,
                        totalStorageKb = frame.totalStorageKb,
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
            }
            is MeshCoreFrame.StatsCore -> {
                repo.updateDevice {
                    it.copy(
                        batteryMv = frame.batteryMv,
                        batteryPercent = MeshCoreCodec.estimateLiIonPercent(frame.batteryMv),
                        uptimeSecs = frame.uptimeSecs,
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
            }
            is MeshCoreFrame.StatsRadio -> {
                repo.updateDevice {
                    it.copy(
                        noiseFloorDbm = frame.noiseFloorDbm,
                        lastRssiDbm = frame.lastRssiDbm,
                        lastSnrDb = frame.lastSnrDb,
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
            }
            is MeshCoreFrame.Contact -> {
                val hex = frame.publicKey.toHex()
                val favs = repo.snapshot.value.favoriteContactKeys
                pendingContacts.add(
                    MeshContact(
                        publicKeyHex = hex,
                        prefixHex = hex.take(12),
                        nodeType = frame.nodeType,
                        name = frame.advName.ifBlank { hex.take(8) },
                        flags = frame.flags,
                        isFavorite = frame.isFavorite || hex in favs,
                        lastAdvertSec = frame.lastAdvertSec,
                        outPathLen = frame.outPathLen,
                        outPathHex = frame.outPath.toHex(),
                        lat = frame.lat,
                        lon = frame.lon
                    )
                )
            }
            is MeshCoreFrame.EndOfContacts -> {
                repo.setContacts(pendingContacts.toList())
                repo.log("Synced ${pendingContacts.size} contacts (max ${repo.snapshot.value.device.maxContacts})")
                if (repo.snapshot.value.offloadSettings.autoOffloadNodes) {
                    scope.launch { offloadOldNodes(force = false) }
                }
            }
            is MeshCoreFrame.ChannelInfo -> {
                pendingChannels.add(
                    MeshChannel(
                        index = frame.channelIdx,
                        name = frame.name,
                        isPublic = frame.channelIdx == 0
                    )
                )
            }
            is MeshCoreFrame.MsgWaiting -> {
                scope.launch {
                    drainQueuedMessages()
                    onStateChangedForWatch(true)
                }
            }
            is MeshCoreFrame.SendConfirmed -> {
                repo.markMessageAcked(frame.ackCode)
                onStateChangedForWatch(true)
            }
            is MeshCoreFrame.ContactMsgRecv -> {
                handleContactMsg(frame)
            }
            is MeshCoreFrame.ChannelMsgRecv -> {
                handleChannelMsg(frame)
            }
            is MeshCoreFrame.LoginSuccess -> {
                val prefix = frame.pubKeyPrefix.toHex()
                clearRepeaterWatchdog(prefix)
                repo.setRepeaterLoggedIn(prefix, true)
                repo.log("Repeater login OK ($prefix)")
                onStateChangedForWatch(true)
            }
            is MeshCoreFrame.LoginFail -> {
                val prefix = frame.pubKeyPrefix.toHex()
                clearRepeaterWatchdog(prefix)
                repo.setRepeaterLoggedIn(prefix, false)
                repo.log("Repeater login FAILED ($prefix)")
                onStateChangedForWatch(true)
            }
            is MeshCoreFrame.StatusResponse -> {
                val prefix = frame.pubKeyPrefix.toHex()
                clearRepeaterWatchdog(prefix)
                repo.updateRepeaterStatus(
                    prefixHex = prefix,
                    batteryMv = frame.batteryMv,
                    noiseFloorDbm = frame.noiseFloorDbm,
                    lastRssiDbm = frame.lastRssiDbm,
                    lastSnrDb = frame.lastSnrDb,
                    txQueueLen = frame.currTxQueueLen,
                    uptimeSecs = frame.totalUpTimeSecs,
                    airTimeSecs = frame.totalAirTimeSecs,
                    packetsRecv = frame.packetsRecv,
                    packetsSent = frame.packetsSent,
                    errEvents = frame.errEvents
                )
                repo.log("Repeater status $prefix: ${frame.batteryMv}mV SNR ${frame.lastSnrDb}dB")
                onStateChangedForWatch(true)
            }
            is MeshCoreFrame.BinaryResponse -> {
                val repeaterKey = pendingBinaryTags.remove(frame.tag)
                if (repeaterKey != null) {
                    clearRepeaterWatchdog(repeaterKey)
                    val parsed = MeshCoreCodec.parseNeighboursResponse(frame.payload, 8)
                    val neighbours = parsed.entries.map { n ->
                        val hex = n.pubKeyPrefix.toHex()
                        RepeaterNeighbour(
                            prefixHex = hex,
                            name = repo.resolveContactName(hex.take(12)),
                            heardSecondsAgo = n.heardSecondsAgo,
                            snrDb = n.snrDb
                        )
                    }
                    repo.updateRepeaterNeighbours(repeaterKey, neighbours)
                    repo.log("Repeater neighbours: ${neighbours.size}/${parsed.totalCount}")
                    onStateChangedForWatch(true)
                }
            }
            is MeshCoreFrame.AdvertPush -> {
                scope.launch {
                    syncContacts()
                    onStateChangedForWatch(true)
                }
            }
            is MeshCoreFrame.ContactDeletedPush -> {
                repo.log("Radio evicted oldest contact (${frame.publicKey.toHex().take(8)})")
                scope.launch {
                    syncContacts()
                    onStateChangedForWatch(true)
                }
            }
            is MeshCoreFrame.ContactsFullPush -> {
                repo.log("Radio contact storage full (${repo.snapshot.value.device.maxContacts})")
                if (repo.snapshot.value.offloadSettings.autoOffloadNodes) {
                    scope.launch { offloadOldNodes(force = false) }
                }
            }
            else -> Unit
        }

        val currentWaiter = responseWaiter
        if (currentWaiter != null && currentWaiter.first(frame)) {
            currentWaiter.second.complete(frame)
        }
    }

    private fun handleContactMsg(frame: MeshCoreFrame.ContactMsgRecv) {
        val prefixHex = frame.pubKeyPrefix.toHex()
        val contact = repo.resolveContactByPrefix(prefixHex)

        if (frame.txtType == MeshCoreConstants.TxtType.CLI_DATA) {
            clearRepeaterWatchdog(prefixHex)
            repo.appendRepeaterCliOutput(prefixHex, frame.text, clearPending = true)
            onStateChangedForWatch(true)
            return
        }

        val snap = repo.snapshot.value
        val convType = if (contact?.nodeType == NodeType.ROOM) ConversationType.ROOM else ConversationType.DM
        val convId = "dm:${prefixHex.lowercase()}"
        val convTitle = contact?.name?.ifBlank { prefixHex } ?: prefixHex
        val senderPrefix = frame.senderPrefix?.toHex().orEmpty()
        val senderName = if (convType == ConversationType.ROOM && senderPrefix.isNotBlank()) {
            repo.resolveContactName(senderPrefix)
        } else {
            convTitle
        }
        val isMention = MeshCoreCodec.isMentionForNode(
            frame.text,
            snap.device.selfName,
            snap.filters.customKeywords
        )
        val msg = MeshMessage(
            id = "in_${prefixHex}_${frame.senderTimestampSec}_${frame.text.hashCode()}",
            conversationId = convId,
            conversationTitle = convTitle,
            conversationType = convType,
            senderName = senderName,
            senderPrefixHex = senderPrefix.ifBlank { prefixHex },
            text = frame.text,
            timestampSec = frame.senderTimestampSec,
            snr = frame.snrDb,
            pathLen = frame.pathLen,
            txtType = frame.txtType,
            isMention = isMention
        )
        if (repo.addOrUpdateMessage(msg)) {
            val decision = filterEngine.evaluate(msg, repo.snapshot.value.filters)
            if (decision.notifyPhone) filterEngine.postPhoneMessageNotification(msg)
            if (decision.notifyWatch) onNewMessageForWatch(msg)
            onStateChangedForWatch(true)
        }
    }

    private fun handleChannelMsg(frame: MeshCoreFrame.ChannelMsgRecv) {
        val snap = repo.snapshot.value
        val channel = snap.channels.firstOrNull { it.index == frame.channelIdx }
        val channelTitle = channel?.name?.ifBlank { "Channel ${frame.channelIdx}" } ?: "Channel ${frame.channelIdx}"
        val (sender, body) = MeshCoreCodec.parseChannelSenderAndBody(frame.text)
        val isMention = MeshCoreCodec.isMentionForNode(
            body,
            snap.device.selfName,
            snap.filters.customKeywords
        )
        val msg = MeshMessage(
            id = "ch_${frame.channelIdx}_${frame.senderTimestampSec}_${frame.text.hashCode()}",
            conversationId = "ch:${frame.channelIdx}",
            conversationTitle = channelTitle,
            conversationType = ConversationType.CHANNEL,
            senderName = sender,
            text = body,
            timestampSec = frame.senderTimestampSec,
            snr = frame.snrDb,
            pathLen = frame.pathLen,
            txtType = frame.txtType,
            isMention = isMention
        )
        if (repo.addOrUpdateMessage(msg)) {
            val decision = filterEngine.evaluate(msg, repo.snapshot.value.filters)
            if (decision.notifyPhone) filterEngine.postPhoneMessageNotification(msg)
            if (decision.notifyWatch) onNewMessageForWatch(msg)
            onStateChangedForWatch(true)
        }
    }

    private fun chunkMessage(text: String): List<String> {
        val clean = text.trim()
        if (clean.length <= MeshCoreConstants.MAX_TEXT_CHARS) return listOf(clean)
        val chunkLimit = MeshCoreConstants.MAX_TEXT_CHARS - 8
        val parts = clean.chunked(chunkLimit)
        return parts.mapIndexed { idx, part -> "[${idx + 1}/${parts.size}] $part" }
    }
}
