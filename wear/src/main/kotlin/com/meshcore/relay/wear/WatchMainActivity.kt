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
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private object WatchColors {
    val Bg = Color.Black
    val Surface = Color(0xFF10161F)
    val SurfaceElevated = Color(0xFF192331)
    val BubbleIncoming = Color(0xFF1A2433)
    val BubbleOutgoing = Color(0xFF0B5A46)
    val Emerald = Color(0xFF00E5A3)
    val Cyan = Color(0xFF38BDF8)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFF43F5E)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
}

private val WatchColorScheme = ColorScheme(
    primary = WatchColors.Emerald,
    onPrimary = Color(0xFF032118),
    secondary = WatchColors.Cyan,
    onSecondary = Color(0xFF061E2B),
    tertiary = WatchColors.Amber,
    background = WatchColors.Bg,
    onBackground = WatchColors.TextPrimary,
    surfaceContainer = WatchColors.Surface,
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
    val transformationSpec = rememberTransformationSpec()
    val dev = snapshot.device
    val pinned = snapshot.repeaters.firstOrNull { it.isPinned || it.publicKeyHex == snapshot.pinnedRepeaterKey }

    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(
                onClick = onSyncNow,
                buttonSize = EdgeButtonSize.Small,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = WatchColors.SurfaceElevated,
                    contentColor = WatchColors.Cyan
                )
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Sync", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Sync", style = MaterialTheme.typography.labelSmall)
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Compact Radio Status Banner (tappable for Radio Controls)
            item {
                Card(
                    onClick = onOpenRadio,
                    colors = CardDefaults.cardColors(containerColor = WatchColors.Surface),
                    border = BorderStroke(
                        1.dp,
                        (if (dev.bleConnected) WatchColors.Emerald else WatchColors.Rose).copy(alpha = 0.4f)
                    ),
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    (if (dev.bleConnected) WatchColors.Emerald else WatchColors.Rose).copy(alpha = 0.16f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (dev.bleConnected) Icons.Rounded.BluetoothConnected else Icons.Rounded.BluetoothDisabled,
                                contentDescription = null,
                                tint = if (dev.bleConnected) WatchColors.Emerald else WatchColors.Rose,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = dev.selfName.ifBlank { dev.deviceName },
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    dev.bleConnected && !dev.hasBattery -> "Connected · Station"
                                    dev.bleConnected && dev.batteryPercent >= 0 -> "Connected · ${dev.batteryPercent}%"
                                    dev.bleConnected -> "Connected"
                                    phoneConnected -> "Radio offline · Tap"
                                    else -> "Phone waiting"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (dev.bleConnected) WatchColors.Emerald else WatchColors.Amber,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Primary Hub Tile: Messages
            item {
                val hasUnread = snapshot.unreadCount > 0
                Card(
                    onClick = onOpenInbox,
                    colors = CardDefaults.cardColors(
                        containerColor = if (hasUnread) WatchColors.SurfaceElevated else WatchColors.Surface
                    ),
                    border = if (hasUnread) BorderStroke(1.5.dp, WatchColors.Emerald) else null,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(WatchColors.Emerald.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.ChatBubble,
                                contentDescription = null,
                                tint = WatchColors.Emerald,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Messages", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (hasUnread) "${snapshot.unreadCount} unread message(s)" else "DMs, Channels & Rooms",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasUnread) WatchColors.Emerald else WatchColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (hasUnread) {
                            Box(
                                modifier = Modifier
                                    .background(WatchColors.Emerald, CircleShape)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "${snapshot.unreadCount}",
                                    color = Color.Black,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }

            // Secondary Hub Tile: Repeaters
            item {
                Card(
                    onClick = onOpenRepeaters,
                    colors = CardDefaults.cardColors(containerColor = WatchColors.Surface),
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(WatchColors.Cyan.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.CellTower,
                                contentDescription = null,
                                tint = WatchColors.Cyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Repeaters", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            val sub = pinned?.let {
                                val b = if (it.batteryPercent >= 0) "${it.batteryPercent}%" else "Pinned"
                                "★ ${it.name} · $b"
                            } ?: "${snapshot.repeaters.size} discovered"
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = WatchColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Bottom Quick Utility Row: Alerts & Radio (icon buttons with crisp labels)
            item {
                val transform = SurfaceTransformation(transformationSpec)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .graphicsLayer { with(transform) { applyContainerTransformation() } }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FilledTonalIconButton(
                            onClick = onOpenFilters,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (snapshot.filters.muteAll) WatchColors.Amber.copy(alpha = 0.25f) else WatchColors.SurfaceElevated,
                                contentColor = if (snapshot.filters.muteAll) WatchColors.Amber else WatchColors.TextPrimary
                            )
                        ) {
                            Icon(
                                if (snapshot.filters.muteAll) Icons.Rounded.NotificationsOff else Icons.Rounded.Tune,
                                contentDescription = "Alerts"
                            )
                        }
                        Text(
                            if (snapshot.filters.muteAll) "Muted" else "Alerts",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (snapshot.filters.muteAll) WatchColors.Amber else WatchColors.TextSecondary
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FilledTonalIconButton(
                            onClick = onOpenRadio,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = WatchColors.SurfaceElevated,
                                contentColor = WatchColors.Cyan
                            )
                        ) {
                            Icon(Icons.Rounded.Router, contentDescription = "Radio")
                        }
                        Text(
                            "Radio",
                            style = MaterialTheme.typography.labelSmall,
                            color = WatchColors.TextSecondary
                        )
                    }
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
    val transformationSpec = rememberTransformationSpec()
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
            map[id] = ConvItem(id, cleanChannelTitle(ch.name), "No messages yet", 0, ConversationType.CHANNEL, 0L, ch.name)
        }
        snapshot.contacts.filter { it.nodeType == NodeType.CHAT || it.nodeType == NodeType.ROOM }.forEach { c ->
            val id = "dm:${c.prefixHex.lowercase()}"
            val t = if (c.nodeType == NodeType.ROOM) ConversationType.ROOM else ConversationType.DM
            map[id] = ConvItem(id, c.name, if (t == ConversationType.ROOM) "Room server" else "Direct chat", 0, t, 0L, c.name)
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
            val previewText = if (latest.isOutgoing) "You: ${latest.text}" else {
                if (latest.conversationType == ConversationType.DM) latest.text else "${latest.senderName}: ${latest.text}"
            }
            map[id] = ConvItem(
                id = id,
                title = existing?.title ?: fallbackTitle,
                preview = previewText,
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

    val inboxListContent: @Composable (PaddingValues) -> Unit = { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                ListHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text(
                        when (section) {
                            0 -> "Direct Messages"
                            1 -> "Channels"
                            else -> "Rooms"
                        },
                        color = WatchColors.TextPrimary
                    )
                }
            }

            // Curved-safe category selector + compact filters
            item {
                val transform = SurfaceTransformation(transformationSpec)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .graphicsLayer { with(transform) { applyContainerTransformation() } }
                        .padding(horizontal = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
                    ) {
                        listOf(0 to "DMs", 1 to "#Ch", 2 to "Rooms").forEach { (idx, label) ->
                            val selected = section == idx
                            val count = conversations.filter {
                                it.type == when (idx) {
                                    0 -> ConversationType.DM
                                    1 -> ConversationType.CHANNEL
                                    else -> ConversationType.ROOM
                                }
                            }.sumOf { it.unread }
                            CompactButton(
                                onClick = { section = idx },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (selected) WatchColors.Emerald else WatchColors.SurfaceElevated,
                                    contentColor = if (selected) Color.Black else WatchColors.TextPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    if (count > 0) "$label·$count" else label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        CompactButton(
                            onClick = { unreadOnly = !unreadOnly },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (unreadOnly) WatchColors.Cyan else WatchColors.Surface,
                                contentColor = if (unreadOnly) Color.Black else WatchColors.TextSecondary
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(if (unreadOnly) "Unread ✓" else "Unread", style = MaterialTheme.typography.labelSmall)
                        }
                        CompactButton(
                            onClick = {
                                if (searchQuery.isNotEmpty()) {
                                    searchQuery = ""
                                } else {
                                    val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
                                    val ri = RemoteInput.Builder("watch_inbox_search").setLabel("Search chats").build()
                                    RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(ri))
                                    searchLauncher.launch(intent)
                                }
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (searchQuery.isNotEmpty()) WatchColors.Amber else WatchColors.Surface,
                                contentColor = if (searchQuery.isNotEmpty()) Color.Black else WatchColors.TextSecondary
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                if (searchQuery.isNotEmpty()) Icons.Rounded.Close else Icons.Rounded.Search,
                                null,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (searchQuery.isNotEmpty()) searchQuery.take(6) else "Find",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Card(
                        onClick = { repo.requestSyncNow() },
                        colors = CardDefaults.cardColors(containerColor = WatchColors.Surface),
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                    ) {
                        Text(
                            text = if (q.isNotEmpty()) "No match for “$searchQuery”" else "No chats yet · Tap to sync",
                            style = MaterialTheme.typography.bodySmall,
                            color = WatchColors.TextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Google Messages-style conversation rows with circular avatars
            items(filtered, key = { it.id }) { conv ->
                val avatarColor = when (conv.type) {
                    ConversationType.DM -> WatchColors.Cyan
                    ConversationType.CHANNEL -> WatchColors.Emerald
                    ConversationType.ROOM -> WatchColors.Amber
                }
                val avatarChar = when (conv.type) {
                    ConversationType.CHANNEL -> "#"
                    ConversationType.ROOM -> "R"
                    ConversationType.DM -> conv.title.firstOrNull()?.uppercase() ?: "?"
                }
                val hasUnread = conv.unread > 0

                Card(
                    onClick = { onOpenThread(conv.id) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (hasUnread) WatchColors.SurfaceElevated else WatchColors.Surface
                    ),
                    border = if (hasUnread) BorderStroke(1.5.dp, WatchColors.Emerald) else null,
                    shape = RoundedCornerShape(20.dp),
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(avatarColor.copy(alpha = 0.2f))
                                .border(1.dp, avatarColor.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = avatarChar,
                                color = avatarColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = conv.title,
                                    fontWeight = if (hasUnread) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (conv.lastTimestampSec > 0L) {
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = formatShortAge(conv.lastTimestampSec),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (hasUnread) WatchColors.Emerald else WatchColors.TextSecondary,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                            Text(
                                text = conv.preview,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (hasUnread) WatchColors.TextPrimary else WatchColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (hasUnread) {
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
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (snapshot.unreadCount > 0) {
        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                EdgeButton(
                    onClick = { repo.markAllRead() },
                    buttonSize = EdgeButtonSize.Small,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = WatchColors.SurfaceElevated,
                        contentColor = WatchColors.Emerald
                    )
                ) {
                    Icon(Icons.Rounded.DoneAll, contentDescription = "Mark all read", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Read All", style = MaterialTheme.typography.labelSmall)
                }
            }
        ) { inboxListContent(it) }
    } else {
        ScreenScaffold(scrollState = listState) { inboxListContent(it) }
    }
}

@Composable
fun WatchThreadScreen(
    convId: String,
    snapshot: RelaySnapshot,
    repo: WatchRepository
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    // Chronological order (oldest -> newest at the bottom, like Google Messages!)
    val thread = remember(snapshot.messages, convId) {
        snapshot.messages
            .filter { it.conversationId == convId }
            .sortedBy { it.timestampSec }
            .takeLast(25)
    }

    val convTitle = remember(snapshot, convId, thread) {
        when {
            convId.startsWith("ch:") -> {
                val idx = convId.removePrefix("ch:").toIntOrNull()
                val raw = snapshot.channels.firstOrNull { it.index == idx }?.name
                    ?: thread.lastOrNull()?.conversationTitle
                    ?: "Channel"
                if (raw.startsWith("#")) raw else "#$raw"
            }
            else -> {
                val prefix = convId.removePrefix("dm:")
                snapshot.contacts.firstOrNull { it.publicKeyHex.startsWith(prefix, ignoreCase = true) }?.name
                    ?: thread.lastOrNull()?.conversationTitle
                    ?: prefix.take(8)
            }
        }
    }

    val muted = convId in snapshot.filters.mutedConversationIds
    var showQuickReplies by remember { mutableStateOf(false) }
    var pendingQuickReply by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(convId) {
        repo.markConversationRead(convId)
    }

    // Scroll straight to the newest message + reply dock at the bottom
    LaunchedEffect(convId, thread.size) {
        if (thread.isNotEmpty()) {
            listState.scrollToItem(thread.size)
        }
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

    // Native Wear OS Confirmation Dialog for Quick Replies (zero accidental wrist sends)
    AlertDialog(
        visible = pendingQuickReply != null,
        onDismissRequest = { pendingQuickReply = null },
        title = { Text("Send Reply?") },
        text = { Text("“${pendingQuickReply.orEmpty()}”") },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    val toSend = pendingQuickReply
                    pendingQuickReply = null
                    showQuickReplies = false
                    if (!toSend.isNullOrBlank()) sendText(toSend)
                }
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(onClick = { pendingQuickReply = null })
        }
    )

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Conversation Header
            item {
                ListHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text(convTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (thread.isEmpty()) {
                item {
                    val transform = SurfaceTransformation(transformationSpec)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .graphicsLayer { with(transform) { applyContainerTransformation() } }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No messages yet.\nUse Reply below to start chatting.",
                            style = MaterialTheme.typography.bodySmall,
                            color = WatchColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Google Messages-style chat bubbles: Left = incoming, Right = outgoing
            items(thread, key = { it.id }) { msg: MeshMessage ->
                val transform = SurfaceTransformation(transformationSpec)
                val bubbleShape = if (msg.isOutgoing) {
                    RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
                } else {
                    RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .graphicsLayer { with(transform) { applyContainerTransformation() } }
                        .padding(horizontal = 4.dp),
                    horizontalAlignment = if (msg.isOutgoing) Alignment.End else Alignment.Start
                ) {
                    if (!msg.isOutgoing) {
                        Text(
                            text = "${msg.senderName}${msg.snr?.let { " · ${"%.1f".format(it)}dB" } ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = WatchColors.Cyan,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(start = 6.dp, bottom = 2.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .widthIn(max = 152.dp)
                            .clip(bubbleShape)
                            .background(if (msg.isOutgoing) WatchColors.BubbleOutgoing else WatchColors.BubbleIncoming)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = msg.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = WatchColors.TextPrimary
                        )
                    }
                    Text(
                        text = buildString {
                            append(formatClockTime(msg.timestampSec))
                            if (msg.isOutgoing) {
                                append(if (msg.isAcked) " · ✓" else " · Sent")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (msg.isOutgoing && msg.isAcked) WatchColors.Emerald else WatchColors.TextSecondary,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }

            // Bottom Reply Dock (positioned at the bottom like Google Messages for Wear OS)
            item {
                val transform = SurfaceTransformation(transformationSpec)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .graphicsLayer { with(transform) { applyContainerTransformation() } }
                        .padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledIconButton(
                            onClick = {
                                val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
                                val remoteInput = RemoteInput.Builder("watch_voice_reply")
                                    .setLabel("Reply to $convTitle")
                                    .build()
                                RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(remoteInput))
                                voiceLauncher.launch(intent)
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = WatchColors.Emerald,
                                contentColor = Color.Black
                            )
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = "Voice or Type Reply")
                        }

                        FilledTonalIconButton(
                            onClick = { showQuickReplies = !showQuickReplies },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (showQuickReplies) WatchColors.Cyan else WatchColors.SurfaceElevated,
                                contentColor = if (showQuickReplies) Color.Black else WatchColors.TextPrimary
                            )
                        ) {
                            Icon(
                                if (showQuickReplies) Icons.Rounded.KeyboardArrowUp else Icons.AutoMirrored.Rounded.Reply,
                                contentDescription = "Quick Replies"
                            )
                        }
                    }
                    Text(
                        text = "Voice / Type   ·   Quick Replies",
                        style = MaterialTheme.typography.labelSmall,
                        color = WatchColors.TextSecondary,
                        fontSize = 10.sp
                    )
                }
            }

            // Collapsible Quick Replies Dropdown (hidden until tapped)
            if (showQuickReplies) {
                items(snapshot.filters.quickReplies) { qr ->
                    FilledTonalButton(
                        onClick = { pendingQuickReply = qr },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = WatchColors.SurfaceElevated,
                            contentColor = WatchColors.TextPrimary
                        ),
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, null, modifier = Modifier.size(14.dp), tint = WatchColors.Cyan)
                        Spacer(Modifier.width(8.dp))
                        Text(qr, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // Chat Options clearly separated at the bottom
            item {
                ListSubHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text("Chat Options")
                }
            }

            item {
                SwitchButton(
                    checked = muted,
                    onCheckedChange = { repo.toggleConversationMute(convId) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) {
                    Text("Mute this chat")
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
    val transformationSpec = rememberTransformationSpec()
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
                (!favOnly || r.isPinned || r.isFavorite) &&
                    (q.isEmpty() || r.name.lowercase().contains(q) || r.publicKeyHex.lowercase().contains(q))
            }
            .sortedWith(
                compareByDescending<RepeaterState> { it.isPinned || it.isFavorite }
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
                ListHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text("Repeaters (${sortedRepeaters.size})")
                }
            }

            item {
                val transform = SurfaceTransformation(transformationSpec)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .graphicsLayer { with(transform) { applyContainerTransformation() } }
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                ) {
                    CompactButton(
                        onClick = { favOnly = !favOnly },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (favOnly) WatchColors.Amber else WatchColors.SurfaceElevated,
                            contentColor = if (favOnly) Color.Black else WatchColors.TextPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(if (favOnly) "★ Favs ✓" else "★ Favs", style = MaterialTheme.typography.labelSmall)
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
                            containerColor = if (searchQuery.isNotEmpty()) WatchColors.Cyan else WatchColors.SurfaceElevated,
                            contentColor = if (searchQuery.isNotEmpty()) Color.Black else WatchColors.TextPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            if (searchQuery.isNotEmpty()) Icons.Rounded.Close else Icons.Rounded.Search,
                            null,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (searchQuery.isNotEmpty()) searchQuery.take(6) else "Find", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            if (sortedRepeaters.isEmpty()) {
                item {
                    Card(
                        onClick = { repo.requestSyncNow() },
                        colors = CardDefaults.cardColors(containerColor = WatchColors.Surface),
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                    ) {
                        Text(
                            if (snapshot.repeaters.isEmpty()) "No repeaters yet · Tap to sync" else "No repeaters match filter",
                            color = WatchColors.TextSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            items(sortedRepeaters, key = { it.publicKeyHex }) { r ->
                Card(
                    onClick = { onSelectRepeater(r.publicKeyHex) },
                    colors = CardDefaults.cardColors(containerColor = WatchColors.Surface),
                    border = if (r.isPinned || r.isFavorite) BorderStroke(1.dp, WatchColors.Amber.copy(alpha = 0.65f)) else null,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background((if (r.isPinned || r.isFavorite) WatchColors.Amber else WatchColors.Cyan).copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (r.isPinned || r.isFavorite) Icons.Rounded.Star else Icons.Rounded.CellTower,
                                contentDescription = null,
                                tint = if (r.isPinned || r.isFavorite) WatchColors.Amber else WatchColors.Cyan,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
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
    val transformationSpec = rememberTransformationSpec()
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

    AlertDialog(
        visible = confirmReboot,
        onDismissRequest = { confirmReboot = false },
        title = { Text("Reboot ${repeater?.name ?: "Repeater"}?") },
        text = { Text("This restarts the remote repeater over the mesh.") },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    confirmReboot = false
                    repo.sendRepeaterCli(pubKeyHex, "reboot")
                }
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(onClick = { confirmReboot = false })
        }
    )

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
                ListHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text(repeater.name, color = WatchColors.Cyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // Telemetry Dashboard Card (2x2 clean grid)
            item {
                Card(
                    onClick = {},
                    colors = CardDefaults.cardColors(containerColor = WatchColors.Surface),
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                StatTile("BATT", "${repeater.batteryPercent}%", WatchColors.Emerald)
                                StatTile("SNR", "${repeater.lastSnrDb}dB", WatchColors.Cyan)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                StatTile("NOISE", "${repeater.noiseFloorDbm}dBm", WatchColors.TextPrimary)
                                StatTile("UPTIME", "${repeater.uptimeSecs / 3600}h", WatchColors.TextPrimary)
                            }
                        } else if (!repeater.hasSavedPassword && !repeater.isLoggedIn) {
                            Text(
                                "Save password on the phone app first to unlock remote controls.",
                                style = MaterialTheme.typography.labelSmall,
                                color = WatchColors.TextSecondary
                            )
                        } else {
                            Text(
                                "Tap Status below to fetch live telemetry.",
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
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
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
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                    ) {
                        Text("Login (Saved Pwd)")
                    }
                }
            }

            if (canOperate) {
                item {
                    ListSubHeader(
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec)
                    ) {
                        Text("Repeater Controls")
                    }
                }

                item {
                    FilledTonalButton(
                        enabled = !isBusy,
                        onClick = { repo.requestRepeaterStatus(pubKeyHex) },
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                    ) {
                        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp), tint = WatchColors.Emerald)
                        Spacer(Modifier.width(8.dp))
                        Text(if (isBusy) "Working..." else "Refresh Status")
                    }
                }

                item {
                    FilledTonalButton(
                        enabled = !isBusy,
                        onClick = { repo.requestRepeaterNeighbours(pubKeyHex) },
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                    ) {
                        Icon(Icons.Rounded.CellTower, null, modifier = Modifier.size(16.dp), tint = WatchColors.Cyan)
                        Spacer(Modifier.width(8.dp))
                        Text("Fetch Neighbors")
                    }
                }

                item {
                    FilledTonalButton(
                        enabled = !isBusy,
                        onClick = { repo.sendRepeaterCli(pubKeyHex, "advert") },
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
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
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                    ) {
                        Icon(Icons.Rounded.Terminal, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Voice / Type CLI")
                    }
                }

                item {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = { confirmReboot = true },
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                    ) {
                        Icon(Icons.Rounded.PowerSettingsNew, null, modifier = Modifier.size(16.dp), tint = WatchColors.Rose)
                        Spacer(Modifier.width(8.dp))
                        Text("Reboot Repeater", color = WatchColors.Rose)
                    }
                }
            }

            if (repeater.neighbours.isNotEmpty()) {
                item {
                    ListSubHeader(
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec)
                    ) {
                        Text("Neighbors (${repeater.neighbours.size})")
                    }
                }
                items(repeater.neighbours.take(8)) { n ->
                    Card(
                        onClick = {},
                        colors = CardDefaults.cardColors(containerColor = WatchColors.Surface),
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(n.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(
                                "${n.snrDb}dB · ${n.heardSecondsAgo}s",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = WatchColors.Cyan
                            )
                        }
                    }
                }
            }

            if (repeater.lastCliOutput.isNotBlank()) {
                item {
                    ListSubHeader(
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec)
                    ) {
                        Text("CLI Output")
                    }
                }
                item {
                    Card(
                        onClick = {},
                        colors = CardDefaults.cardColors(containerColor = WatchColors.Surface),
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                    ) {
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
private fun StatTile(label: String, value: String, valueColor: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = WatchColors.TextSecondary, fontSize = 9.sp)
        Text(value, fontWeight = FontWeight.Bold, color = valueColor, fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun WatchRadioControlScreen(snapshot: RelaySnapshot, repo: WatchRepository) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val dev = snapshot.device

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                ListHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text("Radio Controls")
                }
            }
            item {
                Card(
                    onClick = {},
                    colors = CardDefaults.cardColors(containerColor = WatchColors.Surface),
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(dev.firmwareModel.ifBlank { dev.deviceName }, fontWeight = FontWeight.Bold, color = WatchColors.Emerald)
                        Text(
                            if (dev.hasBattery && dev.batteryPercent >= 0) {
                                "Battery ${dev.batteryPercent}% (${dev.batteryMv}mV) · TX ${dev.txPowerDbm}dBm"
                            } else {
                                "External Power · TX ${dev.txPowerDbm}dBm"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = WatchColors.TextSecondary
                        )
                        if (dev.radioFreqMhz > 0) {
                            Text(
                                "${"%.3f".format(dev.radioFreqMhz)}MHz · SF${dev.radioSf}",
                                style = MaterialTheme.typography.labelSmall,
                                color = WatchColors.Cyan,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
            item {
                Button(
                    onClick = { repo.sendAdvert(flood = false) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) {
                    Text("Zero-Hop Advert")
                }
            }
            item {
                FilledTonalButton(
                    onClick = { repo.sendAdvert(flood = true) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) {
                    Text("Flood Advert")
                }
            }
            item {
                OutlinedButton(
                    onClick = { repo.reconnectBle() },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) {
                    Text("Reconnect Phone BLE")
                }
            }
            item {
                OutlinedButton(
                    onClick = { repo.requestSyncNow() },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) {
                    Text("Force Sync")
                }
            }
        }
    }
}

@Composable
fun WatchFiltersScreen(snapshot: RelaySnapshot, repo: WatchRepository) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val cfg = snapshot.filters

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                ListHeader(
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier.transformedHeight(this, transformationSpec)
                ) {
                    Text("Notification Filters")
                }
            }
            item {
                SwitchButton(
                    checked = cfg.muteAll,
                    onCheckedChange = { repo.updateFilters(cfg.copy(muteAll = it)) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) { Text("Mute All") }
            }
            item {
                SwitchButton(
                    checked = cfg.muteDms,
                    onCheckedChange = { repo.updateFilters(cfg.copy(muteDms = it)) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) { Text("Mute DMs") }
            }
            item {
                SwitchButton(
                    checked = cfg.muteMentions,
                    onCheckedChange = { repo.updateFilters(cfg.copy(muteMentions = it)) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) { Text("Mute @Mentions") }
            }
            item {
                SwitchButton(
                    checked = cfg.muteRooms,
                    onCheckedChange = { repo.updateFilters(cfg.copy(muteRooms = it)) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) { Text("Mute Rooms") }
            }
            item {
                SwitchButton(
                    checked = cfg.muteChannels,
                    onCheckedChange = { repo.updateFilters(cfg.copy(muteChannels = it)) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) { Text("Mute #Channels") }
            }
            item {
                SwitchButton(
                    checked = cfg.watchOnlyMode,
                    onCheckedChange = { repo.updateFilters(cfg.copy(watchOnlyMode = it)) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) { Text("Watch-Only Mode") }
            }
            item {
                val disconnectLabel = if (!cfg.muteDisconnectAlerts && cfg.disconnectAlertDelaySeconds > 0) {
                    val delayStr = if (cfg.disconnectAlertDelaySeconds >= 60) {
                        "${cfg.disconnectAlertDelaySeconds / 60}m"
                    } else {
                        "${cfg.disconnectAlertDelaySeconds}s"
                    }
                    "Mute Disconnect ($delayStr)"
                } else {
                    "Mute Disconnect"
                }
                SwitchButton(
                    checked = cfg.muteDisconnectAlerts,
                    onCheckedChange = { repo.updateFilters(cfg.copy(muteDisconnectAlerts = it)) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                ) { Text(disconnectLabel) }
            }
        }
    }
}

private fun formatShortAge(timestampSec: Long): String {
    if (timestampSec <= 0L) return ""
    val nowSec = System.currentTimeMillis() / 1000L
    val diff = (nowSec - timestampSec).coerceAtLeast(0L)
    return when {
        diff < 60L -> "now"
        diff < 3600L -> "${diff / 60L}m"
        diff < 86400L -> "${diff / 3600L}h"
        else -> "${diff / 86400L}d"
    }
}

private fun formatClockTime(timestampSec: Long): String {
    if (timestampSec <= 0L) return ""
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampSec * 1000L))
}
