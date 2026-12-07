package com.meshcore.relay.wear

import android.Manifest
import android.app.RemoteInput
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.input.RemoteInputIntentHelper
import com.meshcore.relay.model.ConversationType
import com.meshcore.relay.model.MeshMessage
import com.meshcore.relay.model.NodeType
import com.meshcore.relay.model.RelaySnapshot
import com.meshcore.relay.model.RepeaterState
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.net.URLEncoder

private object WatchColors {
    val Bg = Color.Black
    val Card = Color(0xFF121922)
    val CardAlt = Color(0xFF182230)
    val Emerald = Color(0xFF00E5A3)
    val Cyan = Color(0xFF38BDF8)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFF43F5E)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
}

private val WatchColorScheme = ColorScheme(
    primary = WatchColors.Emerald,
    onPrimary = Color(0xFF042219),
    secondary = WatchColors.Cyan,
    onSecondary = Color(0xFF061E2B),
    tertiary = WatchColors.Amber,
    background = WatchColors.Bg,
    onBackground = WatchColors.TextPrimary,
    surfaceContainer = WatchColors.Card,
    onSurface = WatchColors.TextPrimary,
    onSurfaceVariant = WatchColors.TextSecondary,
    error = WatchColors.Rose
)

class WatchMainActivity : ComponentActivity() {

    private lateinit var repo: WatchRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = WatchRepository.getInstance(this)
        lifecycleScope.launch {
            repo.ensureLoaded()
            repo.requestSyncNow()
        }

        val initialRoute = intent?.getStringExtra("route")

        setContent {
            MaterialTheme(colorScheme = WatchColorScheme) {
                WatchAppRoot(repo = repo, initialRoute = initialRoute)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        repo.startLiveListeners()
    }

    override fun onStop() {
        repo.stopLiveListeners()
        super.onStop()
    }
}

@Composable
fun WatchAppRoot(repo: WatchRepository, initialRoute: String?) {
    val navController = rememberSwipeDismissableNavController()
    val snapshot by repo.snapshot.collectAsState()
    val phoneConnected by repo.phoneConnected.collectAsState()

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                navController.context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        when (initialRoute) {
            "inbox" -> navController.navigate("inbox")
            "repeaters" -> navController.navigate("repeaters")
        }
    }

    AppScaffold(
        timeText = { TimeText() },
        modifier = Modifier.fillMaxSize().background(WatchColors.Bg)
    ) {
        SwipeDismissableNavHost(
            navController = navController,
            startDestination = "home"
        ) {
            composable("home") {
                WatchHomeScreen(
                    snapshot = snapshot,
                    phoneConnected = phoneConnected,
                    onOpenInbox = { navController.navigate("inbox") },
                    onOpenRepeaters = { navController.navigate("repeaters") },
                    onOpenRadio = { navController.navigate("radio") },
                    onOpenFilters = { navController.navigate("filters") },
                    onSyncNow = { repo.requestSyncNow() }
                )
            }
            composable("inbox") {
                WatchInboxScreen(
                    snapshot = snapshot,
                    repo = repo,
                    onOpenThread = { convId ->
                        val encoded = URLEncoder.encode(convId, "UTF-8")
                        navController.navigate("thread/$encoded")
                    }
                )
            }
            composable("thread/{convId}") { entry ->
                val encoded = entry.arguments?.getString("convId").orEmpty()
                val convId = URLDecoder.decode(encoded, "UTF-8")
                WatchThreadScreen(
                    convId = convId,
                    snapshot = snapshot,
                    repo = repo
                )
            }
            composable("repeaters") {
                WatchRepeatersScreen(
                    snapshot = snapshot,
                    repo = repo,
                    onSelectRepeater = { pubKeyHex ->
                        navController.navigate("repeater/$pubKeyHex")
                    }
                )
            }
            composable("repeater/{pubKeyHex}") { entry ->
                val pubKeyHex = entry.arguments?.getString("pubKeyHex").orEmpty()
                WatchRepeaterDetailScreen(
                    pubKeyHex = pubKeyHex,
                    snapshot = snapshot,
                    repo = repo
                )
            }
            composable("radio") {
                WatchRadioControlScreen(snapshot = snapshot, repo = repo)
            }
            composable("filters") {
                WatchFiltersScreen(snapshot = snapshot, repo = repo)
            }
        }
    }
}

@Composable
fun WatchHomeScreen(
    snapshot: RelaySnapshot,
    phoneConnected: Boolean,
    onOpenInbox: () -> Unit,
    onOpenRepeaters: () -> Unit,
    onOpenRadio: () -> Unit,
    onOpenFilters: () -> Unit,
    onSyncNow: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val dev = snapshot.device
    val pinned = snapshot.repeaters.firstOrNull { it.isPinned || it.publicKeyHex == snapshot.pinnedRepeaterKey }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Card(
                    onClick = onOpenRadio,
                    colors = CardDefaults.cardColors(containerColor = WatchColors.Card),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (dev.bleConnected) Icons.Rounded.BluetoothConnected else Icons.Rounded.BluetoothDisabled,
                            contentDescription = null,
                            tint = if (dev.bleConnected) WatchColors.Emerald else WatchColors.Rose,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = dev.selfName.ifBlank { dev.deviceName },
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (dev.bleConnected) {
                                    val pwr = if (!dev.hasBattery) "Station" else if (dev.batteryPercent >= 0) "${dev.batteryPercent}%" else "--"
                                    "BLE OK · $pwr"
                                } else if (phoneConnected) {
                                    "Radio offline (tap)"
                                } else {
                                    "Waiting for phone"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (dev.bleConnected) WatchColors.Emerald else WatchColors.Amber
                            )
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = onOpenInbox,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (snapshot.unreadCount > 0) WatchColors.Emerald else WatchColors.CardAlt,
                        contentColor = if (snapshot.unreadCount > 0) Color.Black else WatchColors.TextPrimary
                    )
                ) {
                    Icon(Icons.Rounded.ChatBubble, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (snapshot.unreadCount > 0) "Messages (${snapshot.unreadCount})" else "Messages",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            item {
                FilledTonalButton(
                    onClick = onOpenRepeaters,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.CellTower, null, modifier = Modifier.size(18.dp), tint = WatchColors.Cyan)
                    Spacer(Modifier.width(8.dp))
                    val rptText = pinned?.let {
                        val b = if (it.batteryPercent >= 0) "${it.batteryPercent}%" else "--"
                        "Repeaters (${it.name.take(6)} $b)"
                    } ?: "Repeaters (${snapshot.repeaters.size})"
                    Text(rptText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            item {
                FilledTonalButton(
                    onClick = onOpenFilters,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        if (snapshot.filters.muteAll) Icons.Rounded.NotificationsOff else Icons.Rounded.Tune,
                        null,
                        modifier = Modifier.size(18.dp),
                        tint = if (snapshot.filters.muteAll) WatchColors.Amber else WatchColors.TextPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(if (snapshot.filters.muteAll) "Alerts: MUTED" else "Alerts & Filters")
                }
            }

            item {
                OutlinedButton(
                    onClick = onSyncNow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sync Phone")
                }
            }
        }
    }
}

@Composable
fun WatchInboxScreen(
    snapshot: RelaySnapshot,
    repo: WatchRepository,
    onOpenThread: (String) -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    var section by remember { mutableIntStateOf(0) } // 0 = DMs, 1 = #Ch, 2 = Rooms
    var unreadOnly by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    data class ConvItem(
        val id: String,
        val title: String,
        val preview: String,
        val unread: Int,
        val type: ConversationType,
        val lastTimestampSec: Long,
        val searchBlob: String
    )

    val conversations = remember(snapshot) {
        fun cleanChannelTitle(raw: String): String {
            val trimmed = raw.trim()
            return if (trimmed.startsWith("#")) trimmed else "#$trimmed"
        }
        val map = linkedMapOf<String, ConvItem>()
        snapshot.channels.forEach { ch ->
            val id = "ch:${ch.index}"
            map[id] = ConvItem(id, cleanChannelTitle(ch.name), "Channel", 0, ConversationType.CHANNEL, 0L, ch.name)
        }
        snapshot.contacts.filter { it.nodeType == NodeType.CHAT || it.nodeType == NodeType.ROOM }.forEach { c ->
            val id = "dm:${c.prefixHex.lowercase()}"
            val t = if (c.nodeType == NodeType.ROOM) ConversationType.ROOM else ConversationType.DM
            map[id] = ConvItem(id, c.name, if (t == ConversationType.ROOM) "Room" else "Direct", 0, t, 0L, c.name)
        }
        snapshot.messages.groupBy { it.conversationId }.forEach { (id, msgs) ->
            val latest = msgs.maxByOrNull { it.timestampSec } ?: return@forEach
            val unread = msgs.count { !it.isOutgoing && !it.isRead }
            val existing = map[id]
            val blob = ((existing?.searchBlob ?: latest.conversationTitle) + " " +
                msgs.take(6).joinToString(" ") { "${it.senderName} ${it.text}" })
            val fallbackTitle = if (latest.conversationType == ConversationType.CHANNEL) {
                cleanChannelTitle(latest.conversationTitle)
            } else {
                latest.conversationTitle
            }
            map[id] = ConvItem(
                id = id,
                title = existing?.title ?: fallbackTitle,
                preview = "${latest.senderName}: ${latest.text}",
                unread = unread,
                type = latest.conversationType,
                lastTimestampSec = latest.timestampSec,
                searchBlob = blob
            )
        }
        map.values.sortedWith(
            compareByDescending<ConvItem> { it.unread > 0 }
                .thenByDescending { it.lastTimestampSec }
                .thenBy { it.title.lowercase() }
        )
    }

    val searchLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val txt = RemoteInput.getResultsFromIntent(res.data ?: return@rememberLauncherForActivityResult)
            ?.getCharSequence("watch_inbox_search")
            ?.toString()
            ?.trim()
        if (txt != null) searchQuery = txt
    }

    val targetType = when (section) {
        0 -> ConversationType.DM
        1 -> ConversationType.CHANNEL
        else -> ConversationType.ROOM
    }
    val q = searchQuery.trim().lowercase()
    val filtered = conversations.filter { conv ->
        conv.type == targetType &&
            (!unreadOnly || conv.unread > 0) &&
            (q.isEmpty() || conv.title.lowercase().contains(q) || conv.searchBlob.lowercase().contains(q))
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Curved-safe header: 3 centered compact pills inset from the round bezel
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
                    ) {
                        listOf(0 to "DMs", 1 to "#Ch", 2 to "Rooms").forEach { (idx, label) ->
                            CompactButton(
                                onClick = { section = idx },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (section == idx) WatchColors.Emerald else WatchColors.CardAlt,
                                    contentColor = if (section == idx) Color.Black else WatchColors.TextPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                    ) {
                        CompactButton(
                            onClick = { unreadOnly = !unreadOnly },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (unreadOnly) WatchColors.Cyan else WatchColors.Card,
                                contentColor = if (unreadOnly) Color.Black else WatchColors.TextSecondary
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(if (unreadOnly) "Unread ✓" else "Unread", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        CompactButton(
                            onClick = {
                                if (searchQuery.isNotEmpty()) {
                                    searchQuery = ""
                                } else {
                                    val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
                                    val ri = RemoteInput.Builder("watch_inbox_search").setLabel("Search").build()
                                    RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(ri))
                                    searchLauncher.launch(intent)
                                }
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (searchQuery.isNotEmpty()) WatchColors.Amber else WatchColors.Card,
                                contentColor = if (searchQuery.isNotEmpty()) Color.Black else WatchColors.TextSecondary
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                if (searchQuery.isNotEmpty()) Icons.Rounded.Close else Icons.Rounded.Search,
                                null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (searchQuery.isNotEmpty()) searchQuery.take(6) else "Find",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (snapshot.unreadCount > 0) {
                item {
                    OutlinedButton(onClick = { repo.markAllRead() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Mark All Read (${snapshot.unreadCount})")
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Card(
                        onClick = { repo.requestSyncNow() },
                        colors = CardDefaults.cardColors(containerColor = WatchColors.Card),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (q.isNotEmpty()) "No match for “$searchQuery”" else "Empty here. Tap to sync from phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = WatchColors.TextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            items(filtered, key = { it.id }) { conv ->
                Card(
                    onClick = { onOpenThread(conv.id) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (conv.unread > 0) WatchColors.CardAlt else WatchColors.Card
                    ),
                    border = if (conv.unread > 0) BorderStroke(1.5.dp, WatchColors.Emerald) else null,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(conv.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                conv.preview,
                                style = MaterialTheme.typography.bodySmall,
                                color = WatchColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (conv.unread > 0) {
                            Spacer(Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .background(WatchColors.Emerald, CircleShape)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "${conv.unread}",
                                    color = Color.Black,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WatchThreadScreen(
    convId: String,
    snapshot: RelaySnapshot,
    repo: WatchRepository
) {
    val listState = rememberTransformingLazyColumnState()
    val thread = remember(snapshot.messages, convId) {
        snapshot.messages.filter { it.conversationId == convId }.sortedByDescending { it.timestampSec }
    }
    val muted = convId in snapshot.filters.mutedConversationIds
    var showQuickReplies by remember { mutableStateOf(false) }
    var pendingQuickReply by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(convId) {
        repo.markConversationRead(convId)
    }

    val sendText: (String) -> Unit = { txt ->
        if (convId.startsWith("ch:")) {
            val idx = convId.removePrefix("ch:").toIntOrNull() ?: 0
            repo.sendChannelMessage(idx, txt)
        } else {
            val prefix = convId.removePrefix("dm:")
            val contact = snapshot.contacts.firstOrNull { it.publicKeyHex.startsWith(prefix, ignoreCase = true) }
            repo.sendDirectMessage(contact?.publicKeyHex ?: prefix, txt)
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val data = res.data ?: return@rememberLauncherForActivityResult
        val text = RemoteInput.getResultsFromIntent(data)
            ?.getCharSequence("watch_voice_reply")
            ?.toString()
            ?.trim()
        if (!text.isNullOrEmpty()) sendText(text)
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (pendingQuickReply != null) {
                val qrToSend = pendingQuickReply!!
                item {
                    Card(
                        onClick = {},
                        colors = CardDefaults.cardColors(containerColor = WatchColors.CardAlt),
                        border = BorderStroke(1.5.dp, WatchColors.Amber),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Send quick reply?",
                                style = MaterialTheme.typography.labelMedium,
                                color = WatchColors.Amber,
                                fontWeight = FontWeight.Bold
                            )
                            Text("“$qrToSend”", style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    onClick = {
                                        sendText(qrToSend)
                                        pendingQuickReply = null
                                        showQuickReplies = false
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Send", maxLines = 1) }
                                OutlinedButton(
                                    onClick = { pendingQuickReply = null },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Cancel", maxLines = 1) }
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
                        val remoteInput = RemoteInput.Builder("watch_voice_reply")
                            .setLabel("Reply on MeshCore")
                            .build()
                        RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(remoteInput))
                        voiceLauncher.launch(intent)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Mic, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Voice / Type Reply")
                }
            }

            item {
                FilledTonalButton(
                    onClick = { showQuickReplies = !showQuickReplies },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        if (showQuickReplies) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Quick Replies (${snapshot.filters.quickReplies.size})")
                }
            }

            if (showQuickReplies) {
                items(snapshot.filters.quickReplies) { qr ->
                    FilledTonalButton(
                        onClick = { pendingQuickReply = qr },
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = WatchColors.CardAlt),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, null, modifier = Modifier.size(14.dp), tint = WatchColors.Cyan)
                        Spacer(Modifier.width(6.dp))
                        Text(qr, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            item {
                SwitchButton(
                    checked = muted,
                    onCheckedChange = { repo.toggleConversationMute(convId) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Mute this chat")
                }
            }

            items(thread.take(15), key = { it.id }) { msg: MeshMessage ->
                Card(
                    onClick = {},
                    colors = CardDefaults.cardColors(
                        containerColor = if (msg.isOutgoing) Color(0xFF0A2A22) else WatchColors.Card
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text(
                            text = "${msg.senderName}${msg.snr?.let { " · ${"%.1f".format(it)}dB" } ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = WatchColors.Cyan
                        )
                        Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                        if (msg.isOutgoing) {
                            Text(
                                if (msg.isAcked) "✓ ACK" else "Sent",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (msg.isAcked) WatchColors.Emerald else WatchColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WatchRepeatersScreen(
    snapshot: RelaySnapshot,
    repo: WatchRepository,
    onSelectRepeater: (String) -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    var favOnly by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val searchLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val txt = RemoteInput.getResultsFromIntent(res.data ?: return@rememberLauncherForActivityResult)
            ?.getCharSequence("watch_rpt_search")
            ?.toString()
            ?.trim()
        if (txt != null) searchQuery = txt
    }

    val q = searchQuery.trim().lowercase()
    val sortedRepeaters = remember(snapshot.repeaters, favOnly, q) {
        snapshot.repeaters
            .filter { r ->
                (!favOnly || r.isPinned) &&
                    (q.isEmpty() || r.name.lowercase().contains(q) || r.publicKeyHex.lowercase().contains(q))
            }
            .sortedWith(
                compareByDescending<RepeaterState> { it.isPinned }
                    .thenByDescending { it.isLoggedIn }
                    .thenBy { it.name.lowercase() }
            )
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Repeaters (${sortedRepeaters.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                        CompactButton(
                            onClick = { favOnly = !favOnly },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (favOnly) WatchColors.Amber else WatchColors.CardAlt,
                                contentColor = if (favOnly) Color.Black else WatchColors.TextPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(if (favOnly) "★ Favs ✓" else "★ Favs", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        CompactButton(
                            onClick = {
                                if (searchQuery.isNotEmpty()) {
                                    searchQuery = ""
                                } else {
                                    val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
                                    val ri = RemoteInput.Builder("watch_rpt_search").setLabel("Search repeaters").build()
                                    RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(ri))
                                    searchLauncher.launch(intent)
                                }
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (searchQuery.isNotEmpty()) WatchColors.Cyan else WatchColors.CardAlt,
                                contentColor = if (searchQuery.isNotEmpty()) Color.Black else WatchColors.TextPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                if (searchQuery.isNotEmpty()) Icons.Rounded.Close else Icons.Rounded.Search,
                                null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (searchQuery.isNotEmpty()) searchQuery.take(6) else "Find", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }

            if (sortedRepeaters.isEmpty()) {
                item {
                    Card(onClick = { repo.requestSyncNow() }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            if (snapshot.repeaters.isEmpty()) "No repeaters yet. Tap to sync from phone." else "No repeaters match filter.",
                            color = WatchColors.TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            items(sortedRepeaters, key = { it.publicKeyHex }) { r ->
                Card(
                    onClick = { onSelectRepeater(r.publicKeyHex) },
                    colors = CardDefaults.cardColors(containerColor = WatchColors.Card),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = when {
                                    r.pendingAction != null -> r.pendingAction!!
                                    r.batteryMv > 0 -> "${r.batteryPercent}% · SNR ${r.lastSnrDb}dB"
                                    r.isLoggedIn -> "Logged in"
                                    r.hasSavedPassword -> "Saved pwd · Tap"
                                    else -> "Set pwd on phone"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    r.pendingAction != null -> WatchColors.Amber
                                    r.batteryMv > 0 -> WatchColors.Emerald
                                    else -> WatchColors.TextSecondary
                                }
                            )
                        }
                        if (r.isPinned) {
                            Icon(Icons.Rounded.Star, null, tint = WatchColors.Amber, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WatchRepeaterDetailScreen(
    pubKeyHex: String,
    snapshot: RelaySnapshot,
    repo: WatchRepository
) {
    val listState = rememberTransformingLazyColumnState()
    val repeater = snapshot.repeaters.firstOrNull { it.publicKeyHex == pubKeyHex }
    var confirmReboot by remember { mutableStateOf(false) }

    val cliLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val cmd = RemoteInput.getResultsFromIntent(res.data ?: return@rememberLauncherForActivityResult)
            ?.getCharSequence("watch_cli_cmd")
            ?.toString()
            ?.trim()
        if (!cmd.isNullOrEmpty()) repo.sendRepeaterCli(pubKeyHex, cmd)
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (repeater == null) {
                item { Text("Repeater not found") }
                return@TransformingLazyColumn
            }

            val isBusy = repeater.pendingAction != null
            val canOperate = repeater.isLoggedIn || (repeater.hasSavedPassword && repeater.hasLoggedInBefore)

            item {
                Card(onClick = {}, colors = CardDefaults.cardColors(containerColor = WatchColors.Card), modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Text(repeater.name, fontWeight = FontWeight.Bold, color = WatchColors.Cyan)
                        if (repeater.pendingAction != null) {
                            Text(repeater.pendingAction!!, style = MaterialTheme.typography.labelSmall, color = WatchColors.Amber)
                        } else if (!repeater.lastActionFeedback.isNullOrBlank()) {
                            Text(
                                repeater.lastActionFeedback!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (repeater.lastActionFeedback!!.startsWith("✗")) WatchColors.Rose else WatchColors.Emerald
                            )
                        }
                        if (repeater.batteryMv > 0) {
                            Text(
                                "Batt: ${repeater.batteryPercent}% (${repeater.batteryMv}mV)",
                                color = WatchColors.Emerald,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "SNR ${repeater.lastSnrDb}dB · Noise ${repeater.noiseFloorDbm}dBm",
                                style = MaterialTheme.typography.labelSmall,
                                color = WatchColors.TextSecondary
                            )
                            Text(
                                "Up ${repeater.uptimeSecs / 3600}h · Q:${repeater.txQueueLen} · RX:${repeater.packetsRecv}",
                                style = MaterialTheme.typography.labelSmall,
                                color = WatchColors.TextSecondary
                            )
                        } else if (!repeater.hasSavedPassword && !repeater.isLoggedIn) {
                            Text(
                                "Save password on the phone app first to unlock remote controls.",
                                style = MaterialTheme.typography.labelSmall,
                                color = WatchColors.TextSecondary
                            )
                        }
                    }
                }
            }

            item {
                SwitchButton(
                    checked = repeater.isPinned,
                    onCheckedChange = { repo.pinRepeater(pubKeyHex) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(if (repeater.isPinned) Icons.Rounded.Star else Icons.Rounded.StarOutline, null, tint = WatchColors.Amber)
                    Spacer(Modifier.width(6.dp))
                    Text("Favorite / Pin")
                }
            }

            if (repeater.hasSavedPassword && !repeater.isLoggedIn) {
                item {
                    Button(
                        enabled = !isBusy,
                        onClick = { repo.loginRepeater(pubKeyHex) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Login (Saved Pwd)")
                    }
                }
            }

            if (canOperate) {
                item {
                    FilledTonalButton(
                        enabled = !isBusy,
                        onClick = { repo.requestRepeaterStatus(pubKeyHex) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isBusy) "Working..." else "Refresh Telemetry")
                    }
                }

                item {
                    FilledTonalButton(
                        enabled = !isBusy,
                        onClick = { repo.requestRepeaterNeighbours(pubKeyHex) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Fetch Neighbors")
                    }
                }

                item {
                    FilledTonalButton(
                        enabled = !isBusy,
                        onClick = { repo.sendRepeaterCli(pubKeyHex, "advert") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Trigger Advert")
                    }
                }

                item {
                    FilledTonalButton(
                        enabled = !isBusy,
                        onClick = {
                            val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
                            val ri = RemoteInput.Builder("watch_cli_cmd").setLabel("Repeater CLI").build()
                            RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(ri))
                            cliLauncher.launch(intent)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Terminal, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Voice / Type CLI")
                    }
                }

                item {
                    if (!confirmReboot) {
                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = { confirmReboot = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Reboot Repeater", color = WatchColors.Rose)
                        }
                    } else {
                        Button(
                            onClick = {
                                confirmReboot = false
                                repo.sendRepeaterCli(pubKeyHex, "reboot")
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = WatchColors.Rose),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Confirm Reboot!")
                        }
                    }
                }
            }

            if (repeater.neighbours.isNotEmpty()) {
                item {
                    Text("Neighbors (${repeater.neighbours.size})", style = MaterialTheme.typography.labelMedium, color = WatchColors.Cyan)
                }
                items(repeater.neighbours.take(8)) { n ->
                    Card(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "${n.name} · ${n.snrDb}dB · ${n.heardSecondsAgo}s",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            if (repeater.lastCliOutput.isNotBlank()) {
                item {
                    Card(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            repeater.lastCliOutput,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = WatchColors.Emerald
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WatchRadioControlScreen(snapshot: RelaySnapshot, repo: WatchRepository) {
    val listState = rememberTransformingLazyColumnState()
    val dev = snapshot.device

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Card(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Text("MeshCore Radio", fontWeight = FontWeight.Bold, color = WatchColors.Emerald)
                        Text(
                            "${dev.firmwareModel.ifBlank { dev.deviceName }} · TX ${dev.txPowerDbm} dBm",
                            style = MaterialTheme.typography.labelSmall,
                            color = WatchColors.TextSecondary
                        )
                        if (dev.radioFreqMhz > 0) {
                            Text(
                                "${"%.3f".format(dev.radioFreqMhz)}MHz SF${dev.radioSf}",
                                style = MaterialTheme.typography.labelSmall,
                                color = WatchColors.Cyan
                            )
                        }
                    }
                }
            }
            item {
                Button(onClick = { repo.sendAdvert(flood = false) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Zero-Hop Advert")
                }
            }
            item {
                FilledTonalButton(onClick = { repo.sendAdvert(flood = true) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Flood Advert")
                }
            }
            item {
                OutlinedButton(onClick = { repo.reconnectBle() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Reconnect Phone BLE")
                }
            }
            item {
                OutlinedButton(onClick = { repo.requestSyncNow() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Force Sync")
                }
            }
        }
    }
}

@Composable
fun WatchFiltersScreen(snapshot: RelaySnapshot, repo: WatchRepository) {
    val listState = rememberTransformingLazyColumnState()
    val cfg = snapshot.filters

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Text(
                    "Notification Filters",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }
            item {
                SwitchButton(
                    checked = cfg.muteAll,
                    onCheckedChange = { repo.updateFilters(cfg.copy(muteAll = it)) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Mute All") }
            }
            item {
                SwitchButton(
                    checked = cfg.muteDms,
                    onCheckedChange = { repo.updateFilters(cfg.copy(muteDms = it)) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Mute DMs") }
            }
            item {
                SwitchButton(
                    checked = cfg.muteMentions,
                    onCheckedChange = { repo.updateFilters(cfg.copy(muteMentions = it)) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Mute @Mentions") }
            }
            item {
                SwitchButton(
                    checked = cfg.muteRooms,
                    onCheckedChange = { repo.updateFilters(cfg.copy(muteRooms = it)) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Mute Rooms") }
            }
            item {
                SwitchButton(
                    checked = cfg.muteChannels,
                    onCheckedChange = { repo.updateFilters(cfg.copy(muteChannels = it)) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Mute #Channels") }
            }
            item {
                SwitchButton(
                    checked = cfg.watchOnlyMode,
                    onCheckedChange = { repo.updateFilters(cfg.copy(watchOnlyMode = it)) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Watch-Only (Quiet Phone)") }
            }
        }
    }
}
