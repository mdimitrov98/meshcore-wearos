package com.meshcore.relay.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.le.ScanFilter
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelUuid
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.meshcore.relay.ble.MeshCoreBleService
import com.meshcore.relay.ble.ScannedMeshDevice
import com.meshcore.relay.data.RelayRepository
import com.meshcore.relay.model.ConversationType
import com.meshcore.relay.model.MeshContact
import com.meshcore.relay.model.MeshMessage
import com.meshcore.relay.model.NodeType
import com.meshcore.relay.model.NotificationFilterConfig
import com.meshcore.relay.model.OffloadSettings
import com.meshcore.relay.model.RelaySnapshot
import com.meshcore.relay.model.RepeaterState
import com.meshcore.relay.protocol.MeshCoreConstants
import com.meshcore.relay.ui.theme.MeshColors
import com.meshcore.relay.ui.theme.MeshCoreRelayTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

class MainActivity : ComponentActivity() {

    private lateinit var repo: RelayRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repo = RelayRepository.getInstance(this)

        lifecycleScope.launch {
            repo.ensureLoaded()
            startRelayServiceIfPermitted()
        }

        setContent {
            MeshCoreRelayTheme {
                RelayAppShell(
                    repo = repo,
                    onEnsureRelayStarted = { startRelayServiceIfPermitted() },
                    onConnectDevice = { addr, name ->
                        val intent = Intent(this, MeshCoreBleService::class.java).apply {
                            action = MeshCoreBleService.ACTION_CONNECT_DEVICE
                            putExtra(MeshCoreBleService.EXTRA_ADDRESS, addr)
                            putExtra(MeshCoreBleService.EXTRA_NAME, name)
                        }
                        startForegroundService(intent)
                        registerCompanionPresence(addr)
                    },
                    onPauseRelay = {
                        val intent = Intent(this, MeshCoreBleService::class.java).apply {
                            action = MeshCoreBleService.ACTION_PAUSE_RELAY
                        }
                        startForegroundService(intent)
                    },
                    onRequestBatteryUnrestricted = {
                        val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:$packageName")
                        }
                        val launched = runCatching { startActivity(directIntent) }.isSuccess
                        if (!launched) {
                            runCatching {
                                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        }
                    }
                )
            }
        }
    }

    private fun startRelayServiceIfPermitted() {
        val hasBle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        if (hasBle) {
            val intent = Intent(this, MeshCoreBleService::class.java).apply {
                action = MeshCoreBleService.ACTION_START_RELAY
            }
            startForegroundService(intent)
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerCompanionPresence(address: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && address.isNotBlank()) {
            val cdm = getSystemService(CompanionDeviceManager::class.java) ?: return
            runCatching { cdm.startObservingDevicePresence(address) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RelayAppShell(
    repo: RelayRepository,
    onEnsureRelayStarted: () -> Unit,
    onConnectDevice: (String, String) -> Unit,
    onPauseRelay: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot by repo.snapshot.collectAsState()
    val logs by repo.logs.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var activeService by remember { mutableStateOf(MeshCoreBleService.instance) }

    LaunchedEffect(Unit) {
        while (true) {
            activeService = MeshCoreBleService.instance
            delay(800L)
        }
    }

    val requiredPermissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    var permsGranted by remember {
        mutableStateOf(
            requiredPermissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permsGranted = results.values.all { it }
        if (permsGranted) onEnsureRelayStarted()
    }

    LaunchedEffect(Unit) {
        if (!permsGranted) permissionLauncher.launch(requiredPermissions)
    }

    val cdmLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            @Suppress("DEPRECATION")
            val scanRes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                data?.getParcelableExtra(CompanionDeviceManager.EXTRA_DEVICE, android.bluetooth.le.ScanResult::class.java)
            } else {
                data?.getParcelableExtra(CompanionDeviceManager.EXTRA_DEVICE)
            }
            val btDev = scanRes?.device
            if (btDev != null) {
                onConnectDevice(btDev.address, btDev.name ?: "MeshCore")
            }
        }
    }

    val launchCdmPair: () -> Unit = {
        val cdm = context.getSystemService(CompanionDeviceManager::class.java)
        if (cdm != null) {
            val filter = BluetoothLeDeviceFilter.Builder()
                .setScanFilter(
                    ScanFilter.Builder()
                        .setServiceUuid(ParcelUuid(UUID.fromString(MeshCoreConstants.BLE_SERVICE_UUID)))
                        .build()
                )
                .build()
            val req = AssociationRequest.Builder()
                .addDeviceFilter(filter)
                .setSingleDevice(false)
                .build()
            cdm.associate(
                req,
                object : CompanionDeviceManager.Callback() {
                    override fun onAssociationPending(intentSender: IntentSender) {
                        cdmLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                    }
                    override fun onFailure(error: CharSequence?) {
                        repo.log("CDM pairing note: $error")
                    }
                },
                null
            )
        }
    }

    Scaffold(
        containerColor = MeshColors.Bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MeshColors.Bg,
                    titleContentColor = MeshColors.TextPrimary
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        snapshot.device.bleConnected -> MeshColors.Emerald
                                        snapshot.device.bleConnecting -> MeshColors.Amber
                                        else -> MeshColors.Rose
                                    }
                                )
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("MeshCore Relay", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (snapshot.device.bleConnected) {
                                    "${snapshot.device.selfName.ifBlank { snapshot.device.deviceName }} · Watch Ready"
                                } else {
                                    "Phone Relay · ${snapshot.device.deviceName}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MeshColors.TextSecondary
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        scope.launch {
                            activeService?.bleManager?.refreshTelemetry()
                            activeService?.wearBridge?.pushSnapshotNow(repo.snapshot.value, alsoDirectMessage = true)
                        }
                    }) {
                        Icon(Icons.Rounded.Sync, contentDescription = "Sync Now", tint = MeshColors.Cyan)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MeshColors.Surface) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Router, contentDescription = "Relay") },
                    label = { Text("Relay") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (snapshot.unreadCount > 0) {
                                    Badge(containerColor = MeshColors.Emerald) {
                                        Text("${snapshot.unreadCount}", color = Color.Black)
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.ChatBubble, contentDescription = "Inbox")
                        }
                    },
                    label = { Text("Inbox") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.CellTower, contentDescription = "Repeaters") },
                    label = { Text("Repeaters") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = "Options") },
                    label = { Text("Options") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (selectedTab) {
                0 -> RelayDashboardTab(
                    snapshot = snapshot,
                    logs = logs,
                    service = activeService,
                    permsGranted = permsGranted,
                    onRequestPermissions = { permissionLauncher.launch(requiredPermissions) },
                    onStartScan = {
                        onEnsureRelayStarted()
                        MeshCoreBleService.instance?.bleManager?.startScan()
                    },
                    onConnectDevice = onConnectDevice,
                    onPauseRelay = onPauseRelay,
                    onPairCompanion = launchCdmPair,
                    onRequestBatteryUnrestricted = onRequestBatteryUnrestricted
                )
                1 -> InboxTab(
                    snapshot = snapshot,
                    repo = repo,
                    service = activeService
                )
                2 -> RepeatersTab(
                    snapshot = snapshot,
                    repo = repo,
                    service = activeService
                )
                3 -> OptionsAndFiltersTab(
                    snapshot = snapshot,
                    repo = repo,
                    service = activeService,
                    onConnectDevice = onConnectDevice
                )
            }
        }
    }
}

@Composable
fun RelayDashboardTab(
    snapshot: RelaySnapshot,
    logs: List<String>,
    service: MeshCoreBleService?,
    permsGranted: Boolean,
    onRequestPermissions: () -> Unit,
    onStartScan: () -> Unit,
    onConnectDevice: (String, String) -> Unit,
    onPauseRelay: () -> Unit,
    onPairCompanion: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scanned by (service?.bleManager?.scannedDevices?.collectAsState() ?: remember { mutableStateOf(emptyList()) })
    val isScanning by (service?.bleManager?.isScanning?.collectAsState() ?: remember { mutableStateOf(false) })
    val watchName by (service?.wearBridge?.connectedWatchName?.collectAsState() ?: remember { mutableStateOf(null) })

    val pm = remember { context.getSystemService(PowerManager::class.java) }
    val batteryUnrestricted = remember(snapshot.device.lastUpdatedMs) {
        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    }

    val dev = snapshot.device
    val statusColor by animateColorAsState(
        targetValue = when {
            dev.bleConnected -> MeshColors.Emerald
            dev.bleConnecting -> MeshColors.Amber
            else -> MeshColors.Rose
        },
        label = "bleColor"
    )

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!permsGranted) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MeshColors.Rose.copy(alpha = 0.15f)),
                    border = BorderStroke(1.dp, MeshColors.Rose)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Bluetooth & Notification Permissions Needed", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Grant BLE and Notification permissions so the relay stays alive in the background.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MeshColors.TextSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onRequestPermissions) { Text("Grant Permissions") }
                    }
                }
            }
        }

        // Main Hero Device Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MeshColors.Surface),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = if (dev.bleConnected) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = dev.selfName.ifBlank { dev.deviceName },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when {
                                        dev.bleConnected -> "Connected · ${dev.firmwareModel.ifBlank { dev.deviceAddress }}"
                                        dev.bleConnecting -> "Connecting BLE..."
                                        dev.deviceAddress.isNotBlank() -> "Disconnected (${dev.deviceAddress})"
                                        else -> "No radio paired yet"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MeshColors.TextSecondary
                                )
                            }
                        }
                        if (!dev.hasBattery) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Power, null, tint = MeshColors.Cyan, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Station", style = MaterialTheme.typography.labelMedium, color = MeshColors.Cyan)
                            }
                        } else if (dev.batteryPercent >= 0) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "${dev.batteryPercent}%",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (dev.batteryPercent > 20) MeshColors.Emerald else MeshColors.Rose
                                )
                                Text("${dev.batteryMv} mV", style = MaterialTheme.typography.labelSmall, color = MeshColors.TextSecondary)
                            }
                        }
                    }

                    if (dev.hasBattery && dev.batteryPercent >= 0) {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { (dev.batteryPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                            color = if (dev.batteryPercent > 20) MeshColors.Emerald else MeshColors.Rose,
                            trackColor = MeshColors.SurfaceElevated
                        )
                    }

                    if (dev.radioFreqMhz > 0.0) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "${"%.3f".format(dev.radioFreqMhz)} MHz · BW ${dev.radioBwKhz.toInt()} kHz · SF${dev.radioSf} CR4/${dev.radioCr} · TX ${dev.txPowerDbm} dBm · Noise ${dev.noiseFloorDbm} dBm",
                            style = MaterialTheme.typography.labelSmall,
                            color = MeshColors.Cyan,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    if (dev.deviceContactCount > 0 || snapshot.offloadedContactsCount > 0 || snapshot.archivedMessagesCount > 0) {
                        Spacer(Modifier.height(8.dp))
                        val memRatio = if (dev.maxContacts > 0) dev.deviceContactCount.toFloat() / dev.maxContacts else 0f
                        Text(
                            text = "Radio Nodes: ${dev.deviceContactCount}/${dev.maxContacts} · Offloaded: ${snapshot.offloadedContactsCount} · Archived Msgs: ${snapshot.archivedMessagesCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (memRatio >= 0.9f) MeshColors.Amber else MeshColors.TextSecondary
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (dev.bleConnected || dev.bleConnecting) {
                            OutlinedButton(onClick = onPauseRelay, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.PowerSettingsNew, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pause BLE")
                            }
                        } else if (dev.deviceAddress.isNotBlank()) {
                            Button(
                                onClick = { onConnectDevice(dev.deviceAddress, dev.deviceName) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Reconnect")
                            }
                        }
                        Button(
                            onClick = { scope.launch { service?.bleManager?.sendSelfAdvert(flood = false) } },
                            enabled = dev.bleConnected,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = MeshColors.SurfaceElevated, contentColor = MeshColors.TextPrimary)
                        ) {
                            Text("0-Hop Adv")
                        }
                        Button(
                            onClick = { scope.launch { service?.bleManager?.sendSelfAdvert(flood = true) } },
                            enabled = dev.bleConnected,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = MeshColors.Cyan, contentColor = Color.Black)
                        ) {
                            Text("Flood Adv")
                        }
                    }
                }
            }
        }

        // Wear OS Link & Background Persistence Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MeshColors.Surface),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Watch, null, tint = MeshColors.Cyan)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Wear OS Watch Link", fontWeight = FontWeight.SemiBold)
                            Text(
                                text = watchName?.let { "Connected to $it via Data Layer" }
                                    ?: "Waiting for Wear OS watch app...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MeshColors.TextSecondary
                            )
                        }
                        Icon(
                            if (watchName != null) Icons.Rounded.CheckCircle else Icons.Rounded.Sync,
                            null,
                            tint = if (watchName != null) MeshColors.Emerald else MeshColors.TextSecondary
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Shield, null, tint = if (batteryUnrestricted) MeshColors.Emerald else MeshColors.Amber)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Background Persistence", fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (batteryUnrestricted) {
                                    "Unrestricted battery active — survives Recents swipe"
                                } else {
                                    "Tap Allow so Android never kills BLE when closed"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MeshColors.TextSecondary
                            )
                        }
                        if (!batteryUnrestricted) {
                            TextButton(onClick = onRequestBatteryUnrestricted) { Text("Allow") }
                        }
                    }

                    if (dev.bleConnected && dev.maxTxPowerDbm > 0) {
                        var sliderTx by remember(dev.txPowerDbm) { mutableIntStateOf(dev.txPowerDbm) }
                        Column {
                            Text(
                                "Radio TX Power: $sliderTx dBm (max ${dev.maxTxPowerDbm} dBm)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MeshColors.TextSecondary
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Slider(
                                    value = sliderTx.toFloat(),
                                    onValueChange = { sliderTx = it.toInt() },
                                    valueRange = 1f..dev.maxTxPowerDbm.toFloat().coerceAtLeast(1f),
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { scope.launch { service?.bleManager?.setTxPower(sliderTx) } }) {
                                    Text("Apply")
                                }
                            }
                        }
                    }
                }
            }
        }

        // BLE Scanner & Companion Pairing Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MeshColors.Surface),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Pair MeshCore Radio", fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onPairCompanion) {
                                Text("OS Pair")
                            }
                            Button(onClick = onStartScan, enabled = !isScanning) {
                                Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isScanning) "Scanning..." else "Scan BLE")
                            }
                        }
                    }

                    if (scanned.isEmpty()) {
                        Text(
                            "Tip: Disconnect the stock MeshCore app first (BLE allows 1 active connection). You can mark a device as no-battery in Options.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MeshColors.TextSecondary
                        )
                    } else {
                        scanned.forEach { d: ScannedMeshDevice ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MeshColors.SurfaceElevated)
                                    .clickable { onConnectDevice(d.address, d.name) }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(d.name, fontWeight = FontWeight.Medium)
                                    Text(d.address, style = MaterialTheme.typography.labelSmall, color = MeshColors.TextSecondary)
                                }
                                Text("${d.rssi} dBm", color = MeshColors.Emerald, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }

        // Diagnostic Logs
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MeshColors.Surface),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Relay Event Log", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    if (logs.isEmpty()) {
                        Text("No events yet.", style = MaterialTheme.typography.bodySmall, color = MeshColors.TextSecondary)
                    } else {
                        logs.take(15).forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MeshColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InboxTab(
    snapshot: RelaySnapshot,
    repo: RelayRepository,
    service: MeshCoreBleService?
) {
    val scope = rememberCoroutineScope()
    val archivedMsgs by repo.archivedMessages.collectAsState()
    val offloadedContacts by repo.offloadedContacts.collectAsState()
    var sectionTab by remember { mutableIntStateOf(0) } // 0 = DMs, 1 = Channels, 2 = Rooms
    var unreadOnly by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedConvId by remember { mutableStateOf<String?>(null) }
    var replyText by remember { mutableStateOf("") }

    data class ConvSummary(
        val id: String,
        val title: String,
        val type: ConversationType,
        val lastMessage: MeshMessage?,
        val unread: Int,
        val muted: Boolean,
        val isFavorite: Boolean = false,
        val isOffloaded: Boolean = false,
        val targetPubKeyHex: String? = null,
        val channelIdx: Int? = null,
        val searchableText: String = ""
    )

    val allConvs = remember(snapshot, archivedMsgs, offloadedContacts) {
        val map = linkedMapOf<String, ConvSummary>()
        val favKeysLower = snapshot.favoriteContactKeys.map { it.lowercase() }.toSet()
        snapshot.channels.forEach { ch ->
            val id = "ch:${ch.index}"
            val cleanTitle = if (ch.name.startsWith("#")) ch.name else "#${ch.name}"
            map[id] = ConvSummary(
                id = id,
                title = cleanTitle,
                type = ConversationType.CHANNEL,
                lastMessage = null,
                unread = 0,
                muted = id in snapshot.filters.mutedConversationIds,
                channelIdx = ch.index
            )
        }
        val allKnownContacts = (
            snapshot.contacts.map { it.copy(isOffloaded = false) } +
                offloadedContacts.map { it.copy(isOffloaded = true) }
            ).distinctBy { it.publicKeyHex.lowercase() }

        allKnownContacts.filter { it.nodeType == NodeType.CHAT || it.nodeType == NodeType.ROOM }.forEach { c ->
            val id = "dm:${c.prefixHex.lowercase()}"
            val cType = if (c.nodeType == NodeType.ROOM) ConversationType.ROOM else ConversationType.DM
            val isFav = c.isFavorite || c.publicKeyHex.lowercase() in favKeysLower
            map[id] = ConvSummary(
                id = id,
                title = c.name,
                type = cType,
                lastMessage = null,
                unread = 0,
                muted = id in snapshot.filters.mutedConversationIds,
                isFavorite = isFav,
                isOffloaded = c.isOffloaded,
                targetPubKeyHex = c.publicKeyHex
            )
        }
        val activeIds = snapshot.messages.map { it.id }.toSet()
        val combinedMsgs = snapshot.messages + archivedMsgs.filter { it.id !in activeIds }
        val unreadByConv = snapshot.messages.groupBy { it.conversationId }
            .mapValues { (_, list) -> list.count { !it.isOutgoing && !it.isRead } }
        combinedMsgs.groupBy { it.conversationId }.forEach { (convId, msgs) ->
            val latest = msgs.maxByOrNull { it.timestampSec }
            val unread = unreadByConv[convId] ?: 0
            val joinedText = msgs.sortedByDescending { it.timestampSec }.take(20).joinToString(" ") { "${it.senderName} ${it.text}" }
            val existing = map[convId]
            if (existing != null) {
                map[convId] = existing.copy(lastMessage = latest, unread = unread, searchableText = joinedText)
            } else if (latest != null) {
                val fallbackTitle = if (latest.conversationType == ConversationType.CHANNEL && !latest.conversationTitle.startsWith("#")) {
                    "#${latest.conversationTitle}"
                } else {
                    latest.conversationTitle
                }
                map[convId] = ConvSummary(
                    id = convId,
                    title = fallbackTitle,
                    type = latest.conversationType,
                    lastMessage = latest,
                    unread = unread,
                    muted = convId in snapshot.filters.mutedConversationIds,
                    isFavorite = convId.startsWith("dm:") &&
                        snapshot.favoriteContactKeys.any { it.startsWith(convId.removePrefix("dm:"), ignoreCase = true) },
                    targetPubKeyHex = if (convId.startsWith("dm:")) convId.removePrefix("dm:") else null,
                    channelIdx = if (convId.startsWith("ch:")) convId.removePrefix("ch:").toIntOrNull() else null,
                    searchableText = joinedText
                )
            }
        }
        map.values.sortedWith(
            compareByDescending<ConvSummary> { it.unread > 0 }
                .thenByDescending { it.lastMessage?.timestampSec ?: 0L }
                .thenBy { it.title.lowercase() }
        )
    }

    val activeConv = allConvs.firstOrNull { it.id == selectedConvId }

    if (activeConv != null) {
        LaunchedEffect(activeConv.id) {
            repo.markConversationRead(activeConv.id)
            service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
        }
        val thread = remember(activeConv.id, snapshot.messages, archivedMsgs) {
            repo.getAllMessagesForConversation(activeConv.id)
        }
        val matchingContact = activeConv.targetPubKeyHex?.let { keyOrPrefix ->
            snapshot.contacts.firstOrNull {
                it.publicKeyHex.equals(keyOrPrefix, ignoreCase = true) ||
                    it.prefixHex.equals(keyOrPrefix, ignoreCase = true)
            }?.copy(isOffloaded = false) ?: offloadedContacts.firstOrNull {
                it.publicKeyHex.equals(keyOrPrefix, ignoreCase = true) ||
                    it.prefixHex.equals(keyOrPrefix, ignoreCase = true)
            }?.copy(isOffloaded = true)
        }
        val activeFullKey = matchingContact?.publicKeyHex ?: activeConv.targetPubKeyHex
        val isConvFavorite = activeFullKey != null && (
            matchingContact?.isFavorite == true ||
                snapshot.favoriteContactKeys.any { it.equals(activeFullKey, ignoreCase = true) }
            )

        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = { selectedConvId = null }) { Text("← Back") }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        activeConv.title,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (matchingContact?.isOffloaded == true) {
                        Text(
                            "Saved on Phone · auto-loads when messaged",
                            style = MaterialTheme.typography.labelSmall,
                            color = MeshColors.Cyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (activeFullKey != null) {
                        IconButton(onClick = {
                            val newFav = repo.toggleFavoriteContact(activeFullKey)
                            scope.launch {
                                if (newFav && matchingContact?.isOffloaded == true) {
                                    service?.bleManager?.restoreOffloadedContact(matchingContact)
                                }
                                if (matchingContact != null) {
                                    service?.bleManager?.syncContactFavoriteFlag(matchingContact, newFav)
                                }
                                service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
                            }
                        }) {
                            Icon(
                                if (isConvFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = "Protect & Favorite contact",
                                tint = if (isConvFavorite) MeshColors.Amber else MeshColors.TextSecondary
                            )
                        }
                    }
                    IconButton(onClick = {
                        repo.toggleConversationMute(activeConv.id)
                        service?.wearBridge?.pushFiltersSync(repo.snapshot.value.filters)
                        service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
                    }) {
                        Icon(
                            if (activeConv.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Mute conversation",
                            tint = if (activeConv.muted) MeshColors.Amber else MeshColors.TextSecondary
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(thread, key = { it.id }) { msg ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (msg.isOutgoing) Alignment.End else Alignment.Start
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (msg.isOutgoing) MeshColors.Emerald.copy(alpha = 0.2f) else MeshColors.SurfaceElevated
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(
                                    text = "${msg.senderName}${msg.snr?.let { " · SNR ${"%.1f".format(it)}" } ?: ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MeshColors.Cyan
                                )
                                Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                                if (msg.isOutgoing) {
                                    Text(
                                        text = if (msg.isAcked) "✓ ACK" else "Sent",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (msg.isAcked) MeshColors.Emerald else MeshColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = replyText,
                    onValueChange = { replyText = it },
                    placeholder = { Text("Message ${activeConv.title}...") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    enabled = replyText.isNotBlank() && snapshot.device.bleConnected,
                    onClick = {
                        val toSend = replyText.trim()
                        replyText = ""
                        scope.launch {
                            if (activeConv.channelIdx != null) {
                                service?.bleManager?.sendChannelMessage(activeConv.channelIdx, toSend)
                            } else if (activeConv.targetPubKeyHex != null) {
                                service?.bleManager?.sendDirectMessage(activeConv.targetPubKeyHex, toSend)
                            }
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = MeshColors.Emerald)
                }
            }
        }
        return
    }

    val dmUnread = allConvs.filter { it.type == ConversationType.DM }.sumOf { it.unread }
    val chUnread = allConvs.filter { it.type == ConversationType.CHANNEL }.sumOf { it.unread }
    val roomUnread = allConvs.filter { it.type == ConversationType.ROOM }.sumOf { it.unread }

    Column(Modifier.fillMaxSize()) {
        // Separated DMs / Channels / Rooms tabs (matching stock MeshCore workflow)
        TabRow(
            selectedTabIndex = sectionTab,
            containerColor = MeshColors.Surface,
            contentColor = MeshColors.Emerald
        ) {
            Tab(
                selected = sectionTab == 0,
                onClick = { sectionTab = 0 },
                text = { Text(if (dmUnread > 0) "DMs ($dmUnread)" else "DMs") }
            )
            Tab(
                selected = sectionTab == 1,
                onClick = { sectionTab = 1 },
                text = { Text(if (chUnread > 0) "Channels ($chUnread)" else "Channels") }
            )
            Tab(
                selected = sectionTab == 2,
                onClick = { sectionTab = 2 },
                text = { Text(if (roomUnread > 0) "Rooms ($roomUnread)" else "Rooms") }
            )
        }

        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search contacts, channels, text...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = unreadOnly,
                    onClick = { unreadOnly = !unreadOnly },
                    label = { Text("Unread") }
                )
            }

            val targetType = when (sectionTab) {
                0 -> ConversationType.DM
                1 -> ConversationType.CHANNEL
                else -> ConversationType.ROOM
            }
            val q = searchQuery.trim().lowercase()
            val visible = allConvs.filter { conv ->
                conv.type == targetType &&
                    (!unreadOnly || conv.unread > 0) &&
                    (q.isEmpty() ||
                        conv.title.lowercase().contains(q) ||
                        conv.searchableText.lowercase().contains(q) ||
                        (conv.targetPubKeyHex?.lowercase()?.contains(q) == true))
            }

            if (visible.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (q.isNotEmpty()) "No matches for “$searchQuery”" else "No conversations in this section yet",
                        color = MeshColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(visible, key = { it.id }) { conv ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { selectedConvId = conv.id },
                            colors = CardDefaults.cardColors(containerColor = MeshColors.Surface),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(conv.title, fontWeight = FontWeight.SemiBold)
                                        if (conv.isFavorite) {
                                            Spacer(Modifier.width(6.dp))
                                            Icon(Icons.Rounded.Star, null, modifier = Modifier.size(14.dp), tint = MeshColors.Amber)
                                        }
                                        if (conv.isOffloaded) {
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                "Phone",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MeshColors.Cyan,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(MeshColors.Cyan.copy(alpha = 0.14f))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                        if (conv.muted) {
                                            Spacer(Modifier.width(6.dp))
                                            Icon(Icons.Rounded.NotificationsOff, null, modifier = Modifier.size(14.dp), tint = MeshColors.Amber)
                                        }
                                    }
                                    Text(
                                        text = conv.lastMessage?.let { "${it.senderName}: ${it.text}" } ?: "No messages yet",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MeshColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (conv.unread > 0) {
                                    Badge(containerColor = MeshColors.Emerald) {
                                        Text("${conv.unread}", color = Color.Black)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class RepeaterFilter { ALL, FAVORITES, LOGGED_IN }
private enum class RepeaterSort(val label: String) {
    FAVORITES_FIRST("Favorites"),
    NAME_ASC("A–Z"),
    RECENT_ADVERT("Recent"),
    BATTERY("Battery")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RepeatersTab(
    snapshot: RelaySnapshot,
    repo: RelayRepository,
    service: MeshCoreBleService?
) {
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf(RepeaterFilter.ALL) }
    var sortMode by remember { mutableStateOf(RepeaterSort.FAVORITES_FIRST) }

    var passwordDialogRepeater by remember { mutableStateOf<RepeaterState?>(null) }
    var pwdInput by remember { mutableStateOf("") }
    var cliDialogRepeater by remember { mutableStateOf<RepeaterState?>(null) }
    var cliInput by remember { mutableStateOf("") }
    var rebootConfirmRepeater by remember { mutableStateOf<RepeaterState?>(null) }

    if (passwordDialogRepeater != null) {
        val target = passwordDialogRepeater!!
        AlertDialog(
            onDismissRequest = { passwordDialogRepeater = null },
            title = { Text("Login to ${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pwdInput,
                        onValueChange = { pwdInput = it },
                        label = { Text("Admin / Guest Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Text(
                        "Leave blank for guest login if the repeater allows read-only guest access.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeshColors.TextSecondary
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val p = pwdInput
                    pwdInput = ""
                    passwordDialogRepeater = null
                    scope.launch { service?.bleManager?.loginRepeater(target.publicKeyHex, p) }
                }) { Text(if (pwdInput.isBlank()) "Guest Login" else "Save & Login") }
            },
            dismissButton = {
                TextButton(onClick = { passwordDialogRepeater = null }) { Text("Cancel") }
            }
        )
    }

    if (cliDialogRepeater != null) {
        val target = snapshot.repeaters.firstOrNull { it.publicKeyHex == cliDialogRepeater!!.publicKeyHex } ?: cliDialogRepeater!!
        AlertDialog(
            onDismissRequest = { cliDialogRepeater = null },
            title = { Text("CLI · ${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (target.pendingAction != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(target.pendingAction!!, style = MaterialTheme.typography.labelSmall, color = MeshColors.Amber)
                        }
                    }
                    Text(
                        text = target.lastCliOutput.ifBlank { "No CLI output yet." },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MeshColors.Emerald
                    )
                    OutlinedTextField(
                        value = cliInput,
                        onValueChange = { cliInput = it },
                        label = { Text("Command (e.g. ver, clock, advert)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = target.pendingAction == null && cliInput.isNotBlank(),
                    onClick = {
                        val cmd = cliInput.trim()
                        cliInput = ""
                        scope.launch { service?.bleManager?.sendRepeaterCli(target.publicKeyHex, cmd) }
                    }
                ) { Text("Run") }
            },
            dismissButton = {
                TextButton(onClick = { cliDialogRepeater = null }) { Text("Close") }
            }
        )
    }

    if (rebootConfirmRepeater != null) {
        val target = rebootConfirmRepeater!!
        AlertDialog(
            onDismissRequest = { rebootConfirmRepeater = null },
            title = { Text("Reboot ${target.name}?") },
            text = { Text("This will remotely reboot the repeater node over the mesh.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MeshColors.Rose),
                    onClick = {
                        rebootConfirmRepeater = null
                        scope.launch { service?.bleManager?.sendRepeaterCli(target.publicKeyHex, "reboot") }
                    }
                ) { Text("Reboot") }
            },
            dismissButton = {
                TextButton(onClick = { rebootConfirmRepeater = null }) { Text("Cancel") }
            }
        )
    }

    val q = searchQuery.trim().lowercase()
    val filteredRepeaters = remember(snapshot.repeaters, q, filterMode, sortMode) {
        val base = snapshot.repeaters.filter { r ->
            val matchesSearch = q.isEmpty() ||
                r.name.lowercase().contains(q) ||
                r.publicKeyHex.lowercase().contains(q)
            val matchesFilter = when (filterMode) {
                RepeaterFilter.ALL -> true
                RepeaterFilter.FAVORITES -> r.isPinned || r.isFavorite
                RepeaterFilter.LOGGED_IN -> r.isLoggedIn || r.hasLoggedInBefore
            }
            matchesSearch && matchesFilter
        }
        when (sortMode) {
            RepeaterSort.FAVORITES_FIRST -> base.sortedWith(
                compareByDescending<RepeaterState> { it.isPinned || it.isFavorite }
                    .thenByDescending { !it.isOffloaded }
                    .thenByDescending { it.isLoggedIn }
                    .thenBy { it.name.lowercase() }
            )
            RepeaterSort.NAME_ASC -> base.sortedBy { it.name.lowercase() }
            RepeaterSort.RECENT_ADVERT -> base.sortedByDescending { it.lastAdvertSec }
            RepeaterSort.BATTERY -> base.sortedByDescending { it.batteryPercent }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search repeaters by name or key...") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = filterMode == RepeaterFilter.ALL,
                onClick = { filterMode = RepeaterFilter.ALL },
                label = { Text("All (${snapshot.repeaters.size})") }
            )
            FilterChip(
                selected = filterMode == RepeaterFilter.FAVORITES,
                onClick = { filterMode = RepeaterFilter.FAVORITES },
                label = { Text("Favorites ★") }
            )
            FilterChip(
                selected = filterMode == RepeaterFilter.LOGGED_IN,
                onClick = { filterMode = RepeaterFilter.LOGGED_IN },
                label = { Text("Authorized") }
            )
            RepeaterSort.entries.forEach { sm ->
                FilterChip(
                    selected = sortMode == sm,
                    onClick = { sortMode = sm },
                    label = { Text("Sort: ${sm.label}") }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (filteredRepeaters.isEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MeshColors.Surface)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                text = if (snapshot.repeaters.isEmpty()) "No Repeaters Discovered Yet" else "No Repeaters Match Filter",
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (snapshot.repeaters.isEmpty()) {
                                    "Repeaters appear automatically once your companion radio syncs contacts."
                                } else {
                                    "Try clearing your search or switching back to All."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MeshColors.TextSecondary
                            )
                        }
                    }
                }
            }

            items(filteredRepeaters, key = { it.publicKeyHex }) { r ->
                val isBusy = r.pendingAction != null
                val canOperate = r.isLoggedIn || (r.hasSavedPassword && r.hasLoggedInBefore)

                Card(
                    colors = CardDefaults.cardColors(containerColor = MeshColors.Surface),
                    border = if (r.isPinned || r.isFavorite) BorderStroke(1.dp, MeshColors.Amber.copy(alpha = 0.7f)) else null,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(r.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                val baseStatus = when {
                                    r.isLoggedIn -> "Logged in · ${r.publicKeyHex.take(12)}"
                                    r.hasSavedPassword -> "Saved password · ${r.publicKeyHex.take(12)}"
                                    else -> "Not configured · ${r.publicKeyHex.take(12)}"
                                }
                                Text(
                                    text = if (r.isOffloaded) "$baseStatus · Phone" else baseStatus,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (r.isLoggedIn) MeshColors.Emerald else MeshColors.TextSecondary
                                )
                            }
                            if (r.hasSavedPassword || r.isLoggedIn) {
                                IconButton(onClick = { passwordDialogRepeater = r }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit Password", tint = MeshColors.TextSecondary)
                                }
                            }
                            val isFavOrPinned = r.isPinned || r.isFavorite
                            IconButton(onClick = {
                                val newFav = repo.toggleFavoriteContact(r.publicKeyHex)
                                if (newFav && snapshot.pinnedRepeaterKey == null) {
                                    repo.pinRepeater(r.publicKeyHex)
                                } else if (!newFav && r.isPinned) {
                                    repo.pinRepeater(r.publicKeyHex)
                                }
                                val contact = (snapshot.contacts + repo.offloadedContacts.value).firstOrNull {
                                    it.publicKeyHex.equals(r.publicKeyHex, ignoreCase = true)
                                }
                                scope.launch {
                                    if (newFav && r.isOffloaded && contact != null) {
                                        service?.bleManager?.restoreOffloadedContact(contact)
                                    }
                                    if (contact != null) {
                                        service?.bleManager?.syncContactFavoriteFlag(contact, newFav)
                                    }
                                    service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
                                }
                            }) {
                                Icon(
                                    if (isFavOrPinned) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                    contentDescription = "Favorite / Protect Repeater",
                                    tint = if (isFavOrPinned) MeshColors.Amber else MeshColors.TextSecondary
                                )
                            }
                        }

                        if (r.pendingAction != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MeshColors.Amber.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MeshColors.Amber
                                )
                                Text(r.pendingAction!!, style = MaterialTheme.typography.labelMedium, color = MeshColors.Amber)
                            }
                        } else if (!r.lastActionFeedback.isNullOrBlank()) {
                            Text(
                                text = r.lastActionFeedback!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (r.lastActionFeedback!!.startsWith("✗")) MeshColors.Rose else MeshColors.Emerald
                            )
                        }

                        if (r.batteryMv > 0) {
                            Text(
                                text = "Battery ${r.batteryPercent}% (${r.batteryMv} mV) · SNR ${r.lastSnrDb} dB · Noise ${r.noiseFloorDbm} dBm · Up ${r.uptimeSecs / 3600}h",
                                style = MaterialTheme.typography.labelSmall,
                                color = MeshColors.Cyan,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!r.isLoggedIn) {
                                Button(
                                    enabled = !isBusy,
                                    onClick = {
                                        if (r.hasSavedPassword) {
                                            scope.launch { service?.bleManager?.loginRepeater(r.publicKeyHex, null) }
                                        } else {
                                            passwordDialogRepeater = r
                                        }
                                    }
                                ) {
                                    Text(if (r.hasSavedPassword) "Login" else "Set Password & Login")
                                }
                            }

                            if (canOperate) {
                                Button(
                                    enabled = !isBusy,
                                    onClick = {
                                        scope.launch {
                                            if (!r.isLoggedIn && r.hasSavedPassword) {
                                                service?.bleManager?.loginRepeater(r.publicKeyHex, null)
                                                delay(600L)
                                            }
                                            service?.bleManager?.requestRepeaterStatus(r.publicKeyHex)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Status")
                                }
                                OutlinedButton(
                                    enabled = !isBusy,
                                    onClick = { scope.launch { service?.bleManager?.requestRepeaterNeighbours(r.publicKeyHex) } }
                                ) {
                                    Text("Neighbors")
                                }
                            }
                        }

                        if (canOperate) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistChip(
                                    enabled = !isBusy,
                                    onClick = { scope.launch { service?.bleManager?.sendRepeaterCli(r.publicKeyHex, "advert") } },
                                    label = { Text("Advert") }
                                )
                                AssistChip(
                                    enabled = !isBusy,
                                    onClick = { cliDialogRepeater = r },
                                    label = { Text("CLI") },
                                    leadingIcon = { Icon(Icons.Rounded.Terminal, null, modifier = Modifier.size(16.dp)) }
                                )
                                AssistChip(
                                    enabled = !isBusy,
                                    onClick = { rebootConfirmRepeater = r },
                                    label = { Text("Reboot", color = MeshColors.Rose) }
                                )
                            }
                        }

                        if (r.neighbours.isNotEmpty()) {
                            Text("Neighbors (${r.neighbours.size})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            r.neighbours.take(5).forEach { n ->
                                Text(
                                    text = "• ${n.name} (${n.prefixHex.take(8)}) · SNR ${n.snrDb} dB · ${n.heardSecondsAgo}s ago",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MeshColors.TextSecondary,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OptionsAndFiltersTab(
    snapshot: RelaySnapshot,
    repo: RelayRepository,
    service: MeshCoreBleService?,
    onConnectDevice: (String, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val cfg = snapshot.filters
    val offload = snapshot.offloadSettings
    val offloadedContacts by repo.offloadedContacts.collectAsState()
    var keywordInput by remember { mutableStateOf("") }
    var quickReplyInput by remember { mutableStateOf("") }
    var showOffloadedDialog by remember { mutableStateOf(false) }
    var offloadStatusMsg by remember { mutableStateOf<String?>(null) }

    fun updateFilters(newCfg: NotificationFilterConfig) {
        repo.updateFilters(newCfg)
        service?.wearBridge?.pushFiltersSync(repo.snapshot.value.filters)
        service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
    }

    fun updateOffload(newOffload: OffloadSettings) {
        repo.updateOffloadSettings(newOffload)
        service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Paired Devices & Battery Option
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MeshColors.Surface), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Paired MeshCore Devices", fontWeight = FontWeight.Bold)
                    Text(
                        "Disable “Has Battery” for USB/mains base stations so notifications do not show fake battery percentages.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MeshColors.TextSecondary
                    )
                    if (snapshot.pairedDevices.isEmpty()) {
                        Text("No paired devices saved yet.", style = MaterialTheme.typography.bodySmall, color = MeshColors.TextSecondary)
                    } else {
                        snapshot.pairedDevices.forEach { dev ->
                            val isActive = dev.address.equals(snapshot.device.deviceAddress, ignoreCase = true)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MeshColors.SurfaceElevated)
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = if (isActive) "${dev.name} (Active)" else dev.name,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isActive) MeshColors.Emerald else MeshColors.TextPrimary
                                        )
                                        Text(dev.address, style = MaterialTheme.typography.labelSmall, color = MeshColors.TextSecondary)
                                    }
                                    if (!isActive) {
                                        TextButton(onClick = { onConnectDevice(dev.address, dev.name) }) {
                                            Text("Connect")
                                        }
                                        IconButton(onClick = {
                                            repo.removePairedDevice(dev.address)
                                            service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
                                        }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Forget", tint = MeshColors.Rose)
                                        }
                                    }
                                }
                                FilterToggleRow("Has Battery (unchecked = Station / External Power)", dev.hasBattery) { hasBatt ->
                                    repo.setDeviceHasBattery(dev.address, hasBatt)
                                    service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MeshColors.Surface), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Mute by Message Type (Mirrored with Watch)", fontWeight = FontWeight.Bold)
                    FilterToggleRow("Mute All Notifications", cfg.muteAll) { updateFilters(cfg.copy(muteAll = it)) }
                    FilterToggleRow("Mute Direct Messages (DMs)", cfg.muteDms) { updateFilters(cfg.copy(muteDms = it)) }
                    FilterToggleRow("Mute @Mentions & Keywords", cfg.muteMentions) { updateFilters(cfg.copy(muteMentions = it)) }
                    FilterToggleRow("Mute Rooms", cfg.muteRooms) { updateFilters(cfg.copy(muteRooms = it)) }
                    FilterToggleRow("Mute #Channels", cfg.muteChannels) { updateFilters(cfg.copy(muteChannels = it)) }
                    FilterToggleRow("Watch-Only Alerts (Silent Phone)", cfg.watchOnlyMode) { updateFilters(cfg.copy(watchOnlyMode = it)) }
                    FilterToggleRow("Mute Radio Disconnected Alerts", cfg.muteDisconnectAlerts) {
                        updateFilters(cfg.copy(muteDisconnectAlerts = it))
                    }
                    if (!cfg.muteDisconnectAlerts) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Notify only if disconnected for:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MeshColors.TextSecondary
                        )
                        val delayOptions = listOf(
                            0 to "Immediate",
                            30 to "30s",
                            60 to "1m",
                            180 to "3m",
                            300 to "5m",
                            600 to "10m"
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            delayOptions.forEach { (sec, label) ->
                                FilterChip(
                                    selected = cfg.disconnectAlertDelaySeconds == sec,
                                    onClick = { updateFilters(cfg.copy(disconnectAlertDelaySeconds = sec)) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MeshColors.Surface), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Device Memory & Offloading", fontWeight = FontWeight.Bold)
                    val dev = snapshot.device
                    val nodeRatio = if (dev.maxContacts > 0) (dev.deviceContactCount.toFloat() / dev.maxContacts).coerceIn(0f, 1f) else 0f
                    Text(
                        text = "Radio Nodes: ${dev.deviceContactCount} / ${dev.maxContacts} · Offloaded on Phone: ${offloadedContacts.size} · Archived Messages: ${snapshot.archivedMessagesCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (nodeRatio >= 0.9f) MeshColors.Amber else MeshColors.Cyan
                    )
                    if (dev.maxContacts > 0) {
                        LinearProgressIndicator(
                            progress = { nodeRatio },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                            color = if (nodeRatio >= 0.9f) MeshColors.Amber else MeshColors.Emerald,
                            trackColor = MeshColors.SurfaceElevated
                        )
                    }
                    FilterToggleRow("Auto-Offload Messages (> 200)", offload.autoOffloadMessages) {
                        updateOffload(offload.copy(autoOffloadMessages = it))
                    }
                    FilterToggleRow("Auto-Offload Old Nodes to Phone", offload.autoOffloadNodes) {
                        updateOffload(offload.copy(autoOffloadNodes = it))
                    }
                    Text(
                        text = "Moves non-favorited nodes from radio flash to phone storage so the radio can discover new nodes. Contacts stay visible and messageable in Inbox; only ★ Favorited contacts and repeaters stay on the radio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MeshColors.TextSecondary
                    )
                    if (offload.autoOffloadNodes) {
                        Text(
                            "Trigger auto-offload when radio reaches:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MeshColors.TextSecondary
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(80, 90, 95).forEach { pct ->
                                FilterChip(
                                    selected = offload.nodeOffloadThresholdPercent == pct,
                                    onClick = { updateOffload(offload.copy(nodeOffloadThresholdPercent = pct)) },
                                    label = { Text("$pct%") }
                                )
                            }
                        }
                    }
                    val liveProgress = service?.bleManager?.offloadProgress?.collectAsState()?.value
                    if (liveProgress != null) {
                        Text(liveProgress, style = MaterialTheme.typography.labelSmall, color = MeshColors.Amber)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                scope.launch {
                                    offloadStatusMsg = "Offloading non-favorite nodes..."
                                    val removed = service?.bleManager?.offloadOldNodes(force = true) ?: 0
                                    offloadStatusMsg = if (removed > 0) {
                                        "Offloaded $removed node(s) to phone (kept favorites)."
                                    } else {
                                        "No non-favorite nodes left to offload."
                                    }
                                    service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
                                }
                            },
                            enabled = dev.bleConnected && liveProgress == null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Offload Non-Favorites")
                        }
                        OutlinedButton(
                            onClick = { showOffloadedDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Saved (${offloadedContacts.size})")
                        }
                    }
                    offloadStatusMsg?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.labelSmall, color = MeshColors.Emerald)
                    }
                    if (snapshot.archivedMessagesCount > 0) {
                        TextButton(
                            onClick = {
                                repo.clearArchivedMessages()
                                service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = MeshColors.Rose)
                        ) {
                            Text("Clear ${snapshot.archivedMessagesCount} Archived Messages")
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MeshColors.Surface), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Custom Keyword Priority Alerts", fontWeight = FontWeight.Bold)
                    Text(
                        "Triggers an alert even in muted channels (unless Mentions/All are muted).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MeshColors.TextSecondary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = keywordInput,
                            onValueChange = { keywordInput = it },
                            placeholder = { Text("e.g. urgent, SOS") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            val kw = keywordInput.trim()
                            if (kw.isNotEmpty() && kw !in cfg.customKeywords) {
                                updateFilters(cfg.copy(customKeywords = cfg.customKeywords + kw))
                                keywordInput = ""
                            }
                        }) { Text("Add") }
                    }
                    cfg.customKeywords.forEach { kw ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("• $kw", color = MeshColors.Cyan)
                            TextButton(onClick = { updateFilters(cfg.copy(customKeywords = cfg.customKeywords - kw)) }) {
                                Text("Remove", color = MeshColors.Rose)
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MeshColors.Surface), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Watch Quick Replies", fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = quickReplyInput,
                            onValueChange = { quickReplyInput = it },
                            placeholder = { Text("Add quick reply") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            val qr = quickReplyInput.trim()
                            if (qr.isNotEmpty() && qr !in cfg.quickReplies) {
                                updateFilters(cfg.copy(quickReplies = cfg.quickReplies + qr))
                                quickReplyInput = ""
                            }
                        }) { Text("Add") }
                    }
                    cfg.quickReplies.forEach { qr ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("“$qr”")
                            TextButton(onClick = { updateFilters(cfg.copy(quickReplies = cfg.quickReplies - qr)) }) {
                                Text("Remove", color = MeshColors.Rose)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showOffloadedDialog) {
        OffloadedNodesDialog(
            contacts = offloadedContacts,
            bleConnected = snapshot.device.bleConnected,
            onRestore = { contact ->
                scope.launch {
                    val ok = service?.bleManager?.restoreOffloadedContact(contact) ?: false
                    offloadStatusMsg = if (ok) {
                        "Restored ${contact.name} back to radio."
                    } else {
                        "Could not restore ${contact.name} to radio."
                    }
                    service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
                }
            },
            onDelete = { contact ->
                repo.removeOffloadedContact(contact.publicKeyHex)
                service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
            },
            onClearAll = {
                repo.clearOffloadedContacts()
                service?.wearBridge?.scheduleSnapshotSync(repo.snapshot.value, immediate = true)
            },
            onDismiss = { showOffloadedDialog = false }
        )
    }
}

@Composable
private fun OffloadedNodesDialog(
    contacts: List<MeshContact>,
    bleConnected: Boolean,
    onRestore: (MeshContact) -> Unit,
    onDelete: (MeshContact) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Offloaded Nodes (${contacts.size})") },
        text = {
            if (contacts.isEmpty()) {
                Text(
                    "No offloaded nodes stored on this phone yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MeshColors.TextSecondary
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(contacts, key = { it.publicKeyHex }) { c ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MeshColors.SurfaceElevated)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(c.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${c.nodeType.name} · ${c.prefixHex.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MeshColors.TextSecondary
                                )
                            }
                            TextButton(
                                onClick = { onRestore(c) },
                                enabled = bleConnected
                            ) {
                                Text("Restore")
                            }
                            IconButton(onClick = { onDelete(c) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = MeshColors.Rose)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = {
            if (contacts.isNotEmpty()) {
                TextButton(
                    onClick = onClearAll,
                    colors = ButtonDefaults.textButtonColors(contentColor = MeshColors.Rose)
                ) {
                    Text("Clear All")
                }
            }
        }
    )
}

@Composable
private fun FilterToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
