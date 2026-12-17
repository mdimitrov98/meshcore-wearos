package com.meshcore.relay.data

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.meshcore.relay.model.DeviceStatus
import com.meshcore.relay.model.MeshChannel
import com.meshcore.relay.model.MeshContact
import com.meshcore.relay.model.MeshMessage
import com.meshcore.relay.model.NodeType
import com.meshcore.relay.model.NotificationFilterConfig
import com.meshcore.relay.model.OffloadSettings
import com.meshcore.relay.model.PairedDeviceConfig
import com.meshcore.relay.model.RelaySnapshot
import com.meshcore.relay.model.RepeaterNeighbour
import com.meshcore.relay.model.RepeaterState
import com.meshcore.relay.protocol.MeshCoreCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.relayDataStore by preferencesDataStore(name = "meshcore_relay_store")

class RelayRepository private constructor(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object PrefKeys {
        val PAIRED_ADDRESS = stringPreferencesKey("paired_address")
        val PAIRED_NAME = stringPreferencesKey("paired_name")
        val PAIRED_DEVICES_JSON = stringPreferencesKey("paired_devices_json")
        val AUTO_START = booleanPreferencesKey("auto_start")
        val SNAPSHOT_JSON = stringPreferencesKey("snapshot_json")
        val FILTERS_JSON = stringPreferencesKey("filters_json")
        val OFFLOAD_SETTINGS_JSON = stringPreferencesKey("offload_settings_json")
        val ARCHIVED_MESSAGES_JSON = stringPreferencesKey("archived_messages_json")
        val OFFLOADED_CONTACTS_JSON = stringPreferencesKey("offloaded_contacts_json")
        val FAVORITE_CONTACTS_JSON = stringPreferencesKey("favorite_contacts_json")
        val PINNED_REPEATER = stringPreferencesKey("pinned_repeater")
    }

    @Suppress("DEPRECATION")
    private val encryptedPrefs: SharedPreferences by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "meshcore_repeater_secrets",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            context.getSharedPreferences("meshcore_repeater_secrets_fallback", Context.MODE_PRIVATE)
        }
    }

    private val _snapshot = MutableStateFlow(RelaySnapshot())
    val snapshot: StateFlow<RelaySnapshot> = _snapshot.asStateFlow()

    private val _pairedAddress = MutableStateFlow("")
    val pairedAddress: StateFlow<String> = _pairedAddress.asStateFlow()

    private val _pairedName = MutableStateFlow("")
    val pairedName: StateFlow<String> = _pairedName.asStateFlow()

    private val _autoStartEnabled = MutableStateFlow(true)
    val autoStartEnabled: StateFlow<Boolean> = _autoStartEnabled.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _archivedMessages = MutableStateFlow<List<MeshMessage>>(emptyList())
    val archivedMessages: StateFlow<List<MeshMessage>> = _archivedMessages.asStateFlow()

    private val _offloadedContacts = MutableStateFlow<List<MeshContact>>(emptyList())
    val offloadedContacts: StateFlow<List<MeshContact>> = _offloadedContacts.asStateFlow()

    @Volatile
    private var loaded = false

    suspend fun ensureLoaded() {
        if (loaded) return
        val prefs = context.relayDataStore.data.first()
        val addr = prefs[PrefKeys.PAIRED_ADDRESS].orEmpty()
        val name = prefs[PrefKeys.PAIRED_NAME].orEmpty()
        val autoStart = prefs[PrefKeys.AUTO_START] ?: true
        val filters = prefs[PrefKeys.FILTERS_JSON]?.let {
            runCatching { json.decodeFromString<NotificationFilterConfig>(it) }.getOrNull()
        } ?: NotificationFilterConfig()
        val offloadSettings = prefs[PrefKeys.OFFLOAD_SETTINGS_JSON]?.let {
            runCatching { json.decodeFromString<OffloadSettings>(it) }.getOrNull()
        } ?: OffloadSettings()
        val archivedMsgs = prefs[PrefKeys.ARCHIVED_MESSAGES_JSON]?.let {
            runCatching { json.decodeFromString<List<MeshMessage>>(it) }.getOrNull()
        } ?: emptyList()
        val offloadedNodes = prefs[PrefKeys.OFFLOADED_CONTACTS_JSON]?.let {
            runCatching { json.decodeFromString<List<MeshContact>>(it) }.getOrNull()
        } ?: emptyList()
        val favKeys = prefs[PrefKeys.FAVORITE_CONTACTS_JSON]?.let {
            runCatching { json.decodeFromString<Set<String>>(it) }.getOrNull()
        } ?: emptySet()
        val pinned = prefs[PrefKeys.PINNED_REPEATER]
        val pairedList = prefs[PrefKeys.PAIRED_DEVICES_JSON]?.let {
            runCatching { json.decodeFromString<List<PairedDeviceConfig>>(it) }.getOrNull()
        }?.toMutableList() ?: mutableListOf()

        if (addr.isNotBlank() && pairedList.none { it.address.equals(addr, ignoreCase = true) }) {
            pairedList.add(PairedDeviceConfig(address = addr, name = name.ifBlank { "MeshCore" }, hasBattery = true))
        }

        val activeConfig = pairedList.firstOrNull { it.address.equals(addr, ignoreCase = true) }
        val cachedSnapshot = prefs[PrefKeys.SNAPSHOT_JSON]?.let {
            runCatching { json.decodeFromString<RelaySnapshot>(it) }.getOrNull()
        }

        _pairedAddress.value = addr
        _pairedName.value = name
        _autoStartEnabled.value = autoStart
        _archivedMessages.value = archivedMsgs
        _offloadedContacts.value = offloadedNodes

        if (cachedSnapshot != null) {
            _snapshot.value = cachedSnapshot.copy(
                device = cachedSnapshot.device.copy(
                    bleConnected = false,
                    bleConnecting = false,
                    deviceAddress = addr.ifBlank { cachedSnapshot.device.deviceAddress },
                    deviceName = name.ifBlank { cachedSnapshot.device.deviceName },
                    hasBattery = activeConfig?.hasBattery ?: cachedSnapshot.device.hasBattery,
                    deviceContactCount = cachedSnapshot.contacts.size
                ),
                pairedDevices = pairedList,
                filters = filters,
                offloadSettings = offloadSettings,
                favoriteContactKeys = favKeys,
                archivedMessagesCount = archivedMsgs.size,
                offloadedContactsCount = offloadedNodes.size,
                pinnedRepeaterKey = pinned ?: cachedSnapshot.pinnedRepeaterKey,
                repeaters = cachedSnapshot.repeaters.map { r ->
                    r.copy(
                        isLoggedIn = false,
                        pendingAction = null,
                        hasSavedPassword = getRepeaterPassword(r.publicKeyHex).isNotBlank(),
                        hasLoggedInBefore = hasRepeaterLoggedInBefore(r.publicKeyHex)
                    )
                }
            ).recalculateUnread()
        } else {
            _snapshot.value = RelaySnapshot(
                device = DeviceStatus(
                    deviceAddress = addr,
                    deviceName = name.ifBlank { "Not paired" },
                    hasBattery = activeConfig?.hasBattery ?: true
                ),
                pairedDevices = pairedList,
                filters = filters,
                offloadSettings = offloadSettings,
                favoriteContactKeys = favKeys,
                archivedMessagesCount = archivedMsgs.size,
                offloadedContactsCount = offloadedNodes.size,
                pinnedRepeaterKey = pinned
            )
        }
        loaded = true
    }

    fun log(message: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        _logs.update { current ->
            (listOf("[$ts] $message") + current).take(120)
        }
    }

    fun setPairedDevice(address: String, name: String) {
        val cleanName = name.ifBlank { "MeshCore" }
        _pairedAddress.value = address
        _pairedName.value = cleanName

        _snapshot.update { snap ->
            val existing = snap.pairedDevices.firstOrNull { it.address.equals(address, ignoreCase = true) }
            val updatedEntry = PairedDeviceConfig(
                address = address,
                name = cleanName,
                hasBattery = existing?.hasBattery ?: true,
                lastConnectedMs = System.currentTimeMillis()
            )
            val nextList = listOf(updatedEntry) +
                snap.pairedDevices.filterNot { it.address.equals(address, ignoreCase = true) }
            snap.copy(
                pairedDevices = nextList,
                device = snap.device.copy(
                    deviceAddress = address,
                    deviceName = cleanName,
                    hasBattery = updatedEntry.hasBattery
                )
            )
        }

        scope.launch {
            context.relayDataStore.edit {
                it[PrefKeys.PAIRED_ADDRESS] = address
                it[PrefKeys.PAIRED_NAME] = cleanName
                it[PrefKeys.PAIRED_DEVICES_JSON] = json.encodeToString(_snapshot.value.pairedDevices)
            }
        }
        persistSnapshotAsync()
    }

    fun setDeviceHasBattery(address: String, hasBattery: Boolean) {
        _snapshot.update { snap ->
            val nextList = snap.pairedDevices.map {
                if (it.address.equals(address, ignoreCase = true)) it.copy(hasBattery = hasBattery) else it
            }
            val isCurrent = snap.device.deviceAddress.equals(address, ignoreCase = true)
            snap.copy(
                pairedDevices = nextList,
                device = if (isCurrent) snap.device.copy(hasBattery = hasBattery) else snap.device
            )
        }
        scope.launch {
            context.relayDataStore.edit {
                it[PrefKeys.PAIRED_DEVICES_JSON] = json.encodeToString(_snapshot.value.pairedDevices)
            }
        }
        persistSnapshotAsync()
    }

    fun removePairedDevice(address: String) {
        _snapshot.update { snap ->
            val nextList = snap.pairedDevices.filterNot { it.address.equals(address, ignoreCase = true) }
            snap.copy(pairedDevices = nextList)
        }
        scope.launch {
            context.relayDataStore.edit {
                it[PrefKeys.PAIRED_DEVICES_JSON] = json.encodeToString(_snapshot.value.pairedDevices)
            }
        }
        persistSnapshotAsync()
    }

    fun setAutoStart(enabled: Boolean) {
        _autoStartEnabled.value = enabled
        scope.launch {
            context.relayDataStore.edit { it[PrefKeys.AUTO_START] = enabled }
        }
    }

    fun saveRepeaterPassword(publicKeyHex: String, password: String) {
        if (password.isBlank()) {
            encryptedPrefs.edit().remove("pwd_$publicKeyHex").apply()
        } else {
            encryptedPrefs.edit().putString("pwd_$publicKeyHex", password).apply()
        }
        _snapshot.update { snap ->
            snap.copy(
                contacts = snap.contacts.map {
                    if (it.publicKeyHex == publicKeyHex) it.copy(hasSavedPassword = password.isNotBlank()) else it
                },
                repeaters = snap.repeaters.map {
                    if (it.publicKeyHex == publicKeyHex) it.copy(hasSavedPassword = password.isNotBlank()) else it
                }
            )
        }
        persistSnapshotAsync()
    }

    fun getRepeaterPassword(publicKeyHex: String): String =
        encryptedPrefs.getString("pwd_$publicKeyHex", "").orEmpty()

    private fun hasRepeaterLoggedInBefore(publicKeyHex: String): Boolean =
        encryptedPrefs.getBoolean("logged_$publicKeyHex", false)

    private fun markRepeaterLoggedInBefore(publicKeyHex: String) {
        encryptedPrefs.edit().putBoolean("logged_$publicKeyHex", true).apply()
    }

    fun updateDevice(transform: (DeviceStatus) -> DeviceStatus) {
        _snapshot.update { snap ->
            snap.copy(device = transform(snap.device))
        }
        persistSnapshotAsync()
    }

    fun setContacts(contacts: List<MeshContact>) {
        val favKeys = _snapshot.value.favoriteContactKeys.map { it.lowercase() }.toSet()
        val enriched = contacts.map { contact ->
            val isFav = contact.isFavorite || contact.publicKeyHex.lowercase() in favKeys
            contact.copy(
                hasSavedPassword = getRepeaterPassword(contact.publicKeyHex).isNotBlank(),
                isFavorite = isFav,
                isOffloaded = false
            )
        }
        val activeKeys = enriched.map { it.publicKeyHex.lowercase() }.toSet()
        val remainingOffloaded = _offloadedContacts.value.filterNot {
            it.publicKeyHex.lowercase() in activeKeys
        }
        if (remainingOffloaded.size != _offloadedContacts.value.size) {
            _offloadedContacts.value = remainingOffloaded
            persistOffloadedContactsAsync(remainingOffloaded)
        }

        _snapshot.update { snap ->
            val existingRepeaters = snap.repeaters.associateBy { it.publicKeyHex.lowercase() }
            val pinnedKey = snap.pinnedRepeaterKey
            val allKnownRepeaters = (enriched + remainingOffloaded.map { it.copy(isOffloaded = true) })
                .filter { it.nodeType == NodeType.REPEATER }
                .distinctBy { it.publicKeyHex.lowercase() }

            val mergedRepeaters = allKnownRepeaters.map { r ->
                val hasPwd = getRepeaterPassword(r.publicKeyHex).isNotBlank()
                val loggedBefore = hasRepeaterLoggedInBefore(r.publicKeyHex)
                val prev = existingRepeaters[r.publicKeyHex.lowercase()]
                val isFav = r.isFavorite || r.publicKeyHex.lowercase() in favKeys
                prev?.copy(
                    name = r.name.ifBlank { r.prefixHex },
                    isPinned = r.publicKeyHex.equals(pinnedKey, ignoreCase = true),
                    isFavorite = isFav,
                    isOffloaded = r.isOffloaded,
                    lastAdvertSec = r.lastAdvertSec,
                    hasSavedPassword = hasPwd,
                    hasLoggedInBefore = loggedBefore || prev.hasLoggedInBefore
                ) ?: RepeaterState(
                    publicKeyHex = r.publicKeyHex,
                    name = r.name.ifBlank { r.prefixHex },
                    hasSavedPassword = hasPwd,
                    hasLoggedInBefore = loggedBefore,
                    isPinned = r.publicKeyHex.equals(pinnedKey, ignoreCase = true),
                    isFavorite = isFav,
                    isOffloaded = r.isOffloaded,
                    lastAdvertSec = r.lastAdvertSec
                )
            }
            snap.copy(
                contacts = enriched,
                repeaters = mergedRepeaters,
                offloadedContactsCount = remainingOffloaded.size,
                device = snap.device.copy(deviceContactCount = enriched.size)
            )
        }
        persistSnapshotAsync()
    }

    fun setChannels(channels: List<MeshChannel>) {
        _snapshot.update { it.copy(channels = channels) }
        persistSnapshotAsync()
    }

    fun addOrUpdateMessage(msg: MeshMessage): Boolean {
        var added = false
        var offloadedOverflow: List<MeshMessage> = emptyList()
        _snapshot.update { snap ->
            if (snap.messages.any { it.id == msg.id } || _archivedMessages.value.any { it.id == msg.id }) {
                return@update snap
            }
            added = true
            val sorted = (listOf(msg) + snap.messages)
                .sortedByDescending { it.timestampSec }
            val active = sorted.take(200)
            if (sorted.size > 200 && snap.offloadSettings.autoOffloadMessages) {
                offloadedOverflow = sorted.drop(200)
            }
            val nextArchiveCount = if (offloadedOverflow.isNotEmpty()) {
                (_archivedMessages.value.size + offloadedOverflow.size).coerceAtMost(5000)
            } else {
                _archivedMessages.value.size
            }
            snap.copy(
                messages = active,
                archivedMessagesCount = nextArchiveCount
            ).recalculateUnread()
        }
        if (offloadedOverflow.isNotEmpty()) {
            val merged = (offloadedOverflow + _archivedMessages.value)
                .distinctBy { it.id }
                .sortedByDescending { it.timestampSec }
                .take(5000)
            _archivedMessages.value = merged
            _snapshot.update { it.copy(archivedMessagesCount = merged.size) }
            persistArchivedMessagesAsync(merged)
        }
        if (added) persistSnapshotAsync()
        return added
    }

    fun getAllMessagesForConversation(conversationId: String): List<MeshMessage> {
        val active = _snapshot.value.messages.filter { it.conversationId == conversationId }
        val archived = _archivedMessages.value.filter { it.conversationId == conversationId }
        return (active + archived).distinctBy { it.id }.sortedBy { it.timestampSec }
    }

    fun updateOffloadSettings(settings: OffloadSettings) {
        _snapshot.update { it.copy(offloadSettings = settings) }
        scope.launch {
            context.relayDataStore.edit {
                it[PrefKeys.OFFLOAD_SETTINGS_JSON] = json.encodeToString(settings)
            }
        }
        persistSnapshotAsync()
    }

    fun archiveOffloadedContacts(removedContacts: List<MeshContact>) {
        if (removedContacts.isEmpty()) return
        val nowMs = System.currentTimeMillis()
        val stamped = removedContacts.map { it.copy(offloadedAtMs = nowMs, isOffloaded = true) }
        val removedKeys = removedContacts.map { it.publicKeyHex.lowercase() }.toSet()
        val mergedOffloaded = (stamped + _offloadedContacts.value)
            .distinctBy { it.publicKeyHex.lowercase() }
            .take(2000)
        _offloadedContacts.value = mergedOffloaded
        persistOffloadedContactsAsync(mergedOffloaded)

        _snapshot.update { snap ->
            val remaining = snap.contacts.filterNot { it.publicKeyHex.lowercase() in removedKeys }
            val updatedRepeaters = snap.repeaters.map { r ->
                if (r.publicKeyHex.lowercase() in removedKeys) r.copy(isOffloaded = true) else r
            }
            snap.copy(
                contacts = remaining,
                repeaters = updatedRepeaters,
                offloadedContactsCount = mergedOffloaded.size,
                device = snap.device.copy(deviceContactCount = remaining.size)
            )
        }
        persistSnapshotAsync()
    }

    fun promoteRestoredContact(contact: MeshContact) {
        val keyLower = contact.publicKeyHex.lowercase()
        val updatedOffloaded = _offloadedContacts.value.filterNot {
            it.publicKeyHex.equals(contact.publicKeyHex, ignoreCase = true)
        }
        _offloadedContacts.value = updatedOffloaded
        persistOffloadedContactsAsync(updatedOffloaded)

        val restored = contact.copy(
            isOffloaded = false,
            offloadedAtMs = 0L,
            hasSavedPassword = getRepeaterPassword(contact.publicKeyHex).isNotBlank()
        )
        _snapshot.update { snap ->
            val nextContacts = (listOf(restored) + snap.contacts.filterNot {
                it.publicKeyHex.lowercase() == keyLower
            })
            val nextRepeaters = snap.repeaters.map { r ->
                if (r.publicKeyHex.lowercase() == keyLower) r.copy(isOffloaded = false) else r
            }
            snap.copy(
                contacts = nextContacts,
                repeaters = nextRepeaters,
                offloadedContactsCount = updatedOffloaded.size,
                device = snap.device.copy(deviceContactCount = nextContacts.size)
            )
        }
        persistSnapshotAsync()
    }

    fun removeOffloadedContact(publicKeyHex: String) {
        val updated = _offloadedContacts.value.filterNot { it.publicKeyHex.equals(publicKeyHex, ignoreCase = true) }
        _offloadedContacts.value = updated
        persistOffloadedContactsAsync(updated)
        _snapshot.update { it.copy(offloadedContactsCount = updated.size) }
        persistSnapshotAsync()
    }

    fun clearOffloadedContacts() {
        _offloadedContacts.value = emptyList()
        persistOffloadedContactsAsync(emptyList())
        _snapshot.update { it.copy(offloadedContactsCount = 0) }
        persistSnapshotAsync()
    }

    fun clearArchivedMessages() {
        _archivedMessages.value = emptyList()
        persistArchivedMessagesAsync(emptyList())
        _snapshot.update { it.copy(archivedMessagesCount = 0) }
        persistSnapshotAsync()
    }

    fun toggleFavoriteContact(publicKeyHex: String): Boolean {
        val keyLower = publicKeyHex.lowercase()
        var nowFav = false
        _snapshot.update { snap ->
            val next = snap.favoriteContactKeys.toMutableSet()
            val existing = next.firstOrNull { it.equals(publicKeyHex, ignoreCase = true) }
            if (existing != null) {
                next.remove(existing)
                nowFav = false
            } else {
                next.add(keyLower)
                nowFav = true
            }
            val updatedContacts = snap.contacts.map { c ->
                if (c.publicKeyHex.equals(publicKeyHex, ignoreCase = true)) {
                    val newFlags = if (nowFav) (c.flags or 0x01) else (c.flags and 0x01.inv())
                    c.copy(flags = newFlags, isFavorite = nowFav)
                } else c
            }
            val updatedRepeaters = snap.repeaters.map { r ->
                if (r.publicKeyHex.equals(publicKeyHex, ignoreCase = true)) {
                    r.copy(isFavorite = nowFav)
                } else r
            }
            snap.copy(
                favoriteContactKeys = next,
                contacts = updatedContacts,
                repeaters = updatedRepeaters
            )
        }
        val nextOffloaded = _offloadedContacts.value.map { c ->
            if (c.publicKeyHex.equals(publicKeyHex, ignoreCase = true)) {
                val newFlags = if (nowFav) (c.flags or 0x01) else (c.flags and 0x01.inv())
                c.copy(flags = newFlags, isFavorite = nowFav)
            } else c
        }
        _offloadedContacts.value = nextOffloaded
        persistOffloadedContactsAsync(nextOffloaded)
        val favs = _snapshot.value.favoriteContactKeys
        scope.launch {
            context.relayDataStore.edit {
                it[PrefKeys.FAVORITE_CONTACTS_JSON] = json.encodeToString(favs)
            }
        }
        persistSnapshotAsync()
        return nowFav
    }

    private fun persistArchivedMessagesAsync(list: List<MeshMessage>) {
        scope.launch {
            runCatching {
                context.relayDataStore.edit {
                    it[PrefKeys.ARCHIVED_MESSAGES_JSON] = json.encodeToString(list)
                }
            }
        }
    }

    private fun persistOffloadedContactsAsync(list: List<MeshContact>) {
        scope.launch {
            runCatching {
                context.relayDataStore.edit {
                    it[PrefKeys.OFFLOADED_CONTACTS_JSON] = json.encodeToString(list)
                }
            }
        }
    }

    fun markMessageAcked(ackCrc: Long) {
        if (ackCrc == 0L) return
        _snapshot.update { snap ->
            snap.copy(
                messages = snap.messages.map {
                    if (it.expectedAckCrc == ackCrc) it.copy(isAcked = true) else it
                }
            )
        }
        persistSnapshotAsync()
    }

    fun markConversationRead(conversationId: String) {
        _snapshot.update { snap ->
            snap.copy(
                messages = snap.messages.map {
                    if (it.conversationId == conversationId && !it.isRead) it.copy(isRead = true) else it
                }
            ).recalculateUnread()
        }
        persistSnapshotAsync()
    }

    fun markAllRead() {
        _snapshot.update { snap ->
            snap.copy(
                messages = snap.messages.map { if (!it.isRead) it.copy(isRead = true) else it }
            ).recalculateUnread()
        }
        persistSnapshotAsync()
    }

    fun updateFilters(filters: NotificationFilterConfig, preserveTimestamp: Boolean = false) {
        val stamped = if (preserveTimestamp && filters.updatedAtMs > 0L) {
            filters
        } else {
            filters.copy(updatedAtMs = System.currentTimeMillis())
        }
        _snapshot.update { it.copy(filters = stamped) }
        scope.launch {
            context.relayDataStore.edit {
                it[PrefKeys.FILTERS_JSON] = json.encodeToString(stamped)
            }
        }
        persistSnapshotAsync()
    }

    fun toggleConversationMute(conversationId: String) {
        val current = _snapshot.value.filters
        val nextSet = current.mutedConversationIds.toMutableSet()
        if (!nextSet.add(conversationId)) {
            nextSet.remove(conversationId)
        }
        updateFilters(current.copy(mutedConversationIds = nextSet))
    }

    fun pinRepeater(publicKeyHex: String) {
        val nextPinned = if (_snapshot.value.pinnedRepeaterKey == publicKeyHex) "" else publicKeyHex
        _snapshot.update { snap ->
            snap.copy(
                pinnedRepeaterKey = nextPinned.ifBlank { null },
                repeaters = snap.repeaters.map {
                    it.copy(isPinned = it.publicKeyHex == nextPinned)
                }
            )
        }
        scope.launch {
            context.relayDataStore.edit {
                if (nextPinned.isBlank()) it.remove(PrefKeys.PINNED_REPEATER)
                else it[PrefKeys.PINNED_REPEATER] = nextPinned
            }
        }
        persistSnapshotAsync()
    }

    fun setRepeaterPendingAction(keyOrPrefix: String, action: String?, feedback: String? = null) {
        _snapshot.update { snap ->
            snap.copy(
                repeaters = snap.repeaters.map { r ->
                    if (r.publicKeyHex.startsWith(keyOrPrefix, ignoreCase = true)) {
                        r.copy(
                            pendingAction = action,
                            lastActionFeedback = feedback ?: if (action != null) null else r.lastActionFeedback
                        )
                    } else r
                }
            )
        }
    }

    fun setRepeaterLoggedIn(prefixHex: String, loggedIn: Boolean) {
        _snapshot.update { snap ->
            snap.copy(
                repeaters = snap.repeaters.map { r ->
                    if (r.publicKeyHex.startsWith(prefixHex, ignoreCase = true)) {
                        if (loggedIn) markRepeaterLoggedInBefore(r.publicKeyHex)
                        r.copy(
                            isLoggedIn = loggedIn,
                            hasLoggedInBefore = r.hasLoggedInBefore || loggedIn,
                            pendingAction = null,
                            lastActionFeedback = if (loggedIn) "✓ Logged in" else "✗ Login failed",
                            lastUpdatedMs = System.currentTimeMillis()
                        )
                    } else r
                }
            )
        }
        persistSnapshotAsync()
    }

    fun updateRepeaterStatus(
        prefixHex: String,
        batteryMv: Int,
        noiseFloorDbm: Int,
        lastRssiDbm: Int,
        lastSnrDb: Float,
        txQueueLen: Int,
        uptimeSecs: Long,
        airTimeSecs: Long,
        packetsRecv: Long,
        packetsSent: Long,
        errEvents: Int
    ) {
        _snapshot.update { snap ->
            snap.copy(
                repeaters = snap.repeaters.map { r ->
                    if (r.publicKeyHex.startsWith(prefixHex, ignoreCase = true)) {
                        markRepeaterLoggedInBefore(r.publicKeyHex)
                        r.copy(
                            isLoggedIn = true,
                            hasLoggedInBefore = true,
                            batteryMv = batteryMv,
                            batteryPercent = MeshCoreCodec.estimateLiIonPercent(batteryMv),
                            noiseFloorDbm = noiseFloorDbm,
                            lastRssiDbm = lastRssiDbm,
                            lastSnrDb = lastSnrDb,
                            txQueueLen = txQueueLen,
                            uptimeSecs = uptimeSecs,
                            airTimeSecs = airTimeSecs,
                            packetsRecv = packetsRecv,
                            packetsSent = packetsSent,
                            errEvents = errEvents,
                            pendingAction = null,
                            lastActionFeedback = "✓ Status updated",
                            lastUpdatedMs = System.currentTimeMillis()
                        )
                    } else r
                }
            )
        }
        persistSnapshotAsync()
    }

    fun updateRepeaterNeighbours(publicKeyHex: String, neighbours: List<RepeaterNeighbour>) {
        _snapshot.update { snap ->
            snap.copy(
                repeaters = snap.repeaters.map { r ->
                    if (r.publicKeyHex.equals(publicKeyHex, ignoreCase = true)) {
                        r.copy(
                            neighbours = neighbours,
                            pendingAction = null,
                            lastActionFeedback = "✓ ${neighbours.size} neighbors",
                            lastUpdatedMs = System.currentTimeMillis()
                        )
                    } else r
                }
            )
        }
        persistSnapshotAsync()
    }

    fun appendRepeaterCliOutput(prefixHex: String, output: String, clearPending: Boolean = false) {
        _snapshot.update { snap ->
            snap.copy(
                repeaters = snap.repeaters.map { r ->
                    if (r.publicKeyHex.startsWith(prefixHex, ignoreCase = true)) {
                        val combined = if (r.lastCliOutput.isBlank()) output else "${r.lastCliOutput}\n$output"
                        r.copy(
                            lastCliOutput = combined.takeLast(1200),
                            pendingAction = if (clearPending) null else r.pendingAction,
                            lastActionFeedback = if (clearPending) "✓ CLI reply" else r.lastActionFeedback,
                            lastUpdatedMs = System.currentTimeMillis()
                        )
                    } else r
                }
            )
        }
        persistSnapshotAsync()
    }

    fun resolveContactName(prefixHex: String): String {
        val match = _snapshot.value.contacts.firstOrNull {
            it.publicKeyHex.startsWith(prefixHex, ignoreCase = true)
        } ?: _offloadedContacts.value.firstOrNull {
            it.publicKeyHex.startsWith(prefixHex, ignoreCase = true)
        }
        return match?.name?.ifBlank { prefixHex.take(8) } ?: prefixHex.take(8)
    }

    fun resolveContactByPrefix(prefixHex: String): MeshContact? =
        _snapshot.value.contacts.firstOrNull {
            it.publicKeyHex.startsWith(prefixHex, ignoreCase = true)
        } ?: _offloadedContacts.value.firstOrNull {
            it.publicKeyHex.startsWith(prefixHex, ignoreCase = true)
        }

    private fun RelaySnapshot.recalculateUnread(): RelaySnapshot =
        copy(unreadCount = messages.count { !it.isOutgoing && !it.isRead })

    private fun persistSnapshotAsync() {
        val current = _snapshot.value
        scope.launch {
            runCatching {
                context.relayDataStore.edit {
                    it[PrefKeys.SNAPSHOT_JSON] = json.encodeToString(current)
                }
            }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: RelayRepository? = null

        fun getInstance(context: Context): RelayRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: RelayRepository(context.applicationContext).also { INSTANCE = it }
            }
    }
}
