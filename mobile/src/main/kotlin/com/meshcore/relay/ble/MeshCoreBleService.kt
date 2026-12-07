package com.meshcore.relay.ble

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.meshcore.relay.R
import com.meshcore.relay.data.RelayRepository
import com.meshcore.relay.datalayer.WearRelayBridge
import com.meshcore.relay.model.ConversationType
import com.meshcore.relay.notify.NotificationFilterEngine
import com.meshcore.relay.ui.MainActivity
import kotlinx.coroutines.launch

class MeshCoreBleService : LifecycleService() {

    lateinit var repo: RelayRepository
        private set
    lateinit var filterEngine: NotificationFilterEngine
        private set
    lateinit var wearBridge: WearRelayBridge
        private set
    lateinit var bleManager: MeshCoreBleManager
        private set

    private var manuallyPaused = false

    companion object {
        @Volatile
        var instance: MeshCoreBleService? = null
            private set

        const val NOTIF_ID_SERVICE = 1001
        const val ACTION_START_RELAY = "com.meshcore.relay.ACTION_START_RELAY"
        const val ACTION_CONNECT_DEVICE = "com.meshcore.relay.ACTION_CONNECT_DEVICE"
        const val ACTION_PAUSE_RELAY = "com.meshcore.relay.ACTION_PAUSE_RELAY"
        const val ACTION_SEND_REPLY = "com.meshcore.relay.ACTION_SEND_REPLY"
        const val EXTRA_ADDRESS = "extra_address"
        const val EXTRA_NAME = "extra_name"
        const val EXTRA_CONV_ID = "extra_conv_id"
        const val EXTRA_CONV_TYPE = "extra_conv_type"
        const val EXTRA_TEXT = "extra_text"
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        repo = RelayRepository.getInstance(this)
        filterEngine = NotificationFilterEngine(this).apply { ensureChannels() }
        wearBridge = WearRelayBridge(this)

        bleManager = MeshCoreBleManager(
            context = this,
            repo = repo,
            filterEngine = filterEngine,
            onStateChangedForWatch = { immediate ->
                wearBridge.scheduleSnapshotSync(repo.snapshot.value, immediate = immediate)
                updateForegroundNotification()
            },
            onNewMessageForWatch = { msg ->
                wearBridge.sendNewMessageEvent(msg)
            },
            onConnectionAlertForWatch = { title, body ->
                wearBridge.sendConnectionAlert(title, body)
                filterEngine.postPhoneAlert(title, body)
            }
        )

        startForegroundSafely()

        lifecycleScope.launch {
            repo.ensureLoaded()
            wearBridge.refreshWatchConnection()
            wearBridge.pushSnapshotNow(repo.snapshot.value, alsoDirectMessage = true)
            repo.snapshot.collect {
                updateForegroundNotification()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        startForegroundSafely()

        lifecycleScope.launch {
            repo.ensureLoaded()
            when (intent?.action) {
                ACTION_CONNECT_DEVICE -> {
                    manuallyPaused = false
                    val addr = intent.getStringExtra(EXTRA_ADDRESS).orEmpty()
                    val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
                    if (addr.isNotBlank()) {
                        repo.setPairedDevice(addr, name)
                        bleManager.connect(addr)
                    }
                }
                ACTION_PAUSE_RELAY -> {
                    manuallyPaused = true
                    bleManager.pauseAndDisconnect()
                }
                ACTION_SEND_REPLY -> {
                    val convId = intent.getStringExtra(EXTRA_CONV_ID).orEmpty()
                    val convType = intent.getStringExtra(EXTRA_CONV_TYPE).orEmpty()
                    val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
                    if (convId.isNotBlank() && text.isNotBlank()) {
                        if (convType == ConversationType.CHANNEL.name || convId.startsWith("ch:")) {
                            val idx = convId.removePrefix("ch:").toIntOrNull() ?: 0
                            bleManager.sendChannelMessage(idx, text)
                        } else {
                            val prefix = convId.removePrefix("dm:")
                            val contact = repo.resolveContactByPrefix(prefix)
                            val fullKey = contact?.publicKeyHex ?: prefix
                            bleManager.sendDirectMessage(fullKey, text)
                        }
                    }
                }
                else -> {
                    manuallyPaused = false
                    val addr = repo.pairedAddress.value
                    if (addr.isNotBlank() && !repo.snapshot.value.device.bleConnected && !repo.snapshot.value.device.bleConnecting) {
                        bleManager.connect(addr)
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (!manuallyPaused && repo.pairedAddress.value.isNotBlank()) {
            val restartIntent = Intent(applicationContext, MeshCoreBleService::class.java).apply {
                action = ACTION_START_RELAY
            }
            val pending = PendingIntent.getForegroundService(
                applicationContext,
                404,
                restartIntent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarm = getSystemService(AlarmManager::class.java)
            alarm?.set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 800L,
                pending
            )
        }
    }

    override fun onDestroy() {
        instance = null
        bleManager.pauseAndDisconnect()
        super.onDestroy()
    }

    private fun startForegroundSafely() {
        val notification = buildServiceNotification()
        val hasBtConnect = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasBtConnect) {
            startForeground(
                NOTIF_ID_SERVICE,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIF_ID_SERVICE, notification)
        }
    }

    private fun updateForegroundNotification() {
        val nm = getSystemService(android.app.NotificationManager::class.java) ?: return
        nm.notify(NOTIF_ID_SERVICE, buildServiceNotification())
    }

    private fun buildServiceNotification(): Notification {
        val snap = repo.snapshot.value
        val dev = snap.device
        val statusText = when {
            manuallyPaused -> "Relay paused (tap to resume)"
            dev.bleConnected -> {
                val node = dev.selfName.ifBlank { dev.deviceName }
                val powerPart = if (dev.hasBattery) {
                    val batt = if (dev.batteryPercent >= 0) "${dev.batteryPercent}%" else "--"
                    " · $batt"
                } else {
                    ""
                }
                "Connected · $node$powerPart · ${snap.unreadCount} unread"
            }
            dev.bleConnecting -> "Connecting to ${dev.deviceName}..."
            dev.deviceAddress.isNotBlank() -> "Waiting to reconnect (${dev.deviceName})"
            else -> "Open app to pair MeshCore device"
        }

        val openPending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleActionIntent = Intent(this, MeshCoreBleService::class.java).apply {
            action = if (dev.bleConnected || dev.bleConnecting) ACTION_PAUSE_RELAY else ACTION_START_RELAY
        }
        val togglePending = PendingIntent.getForegroundService(
            this,
            101,
            toggleActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NotificationFilterEngine.CHANNEL_RELAY_SERVICE)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle("MeshCore Watch Relay")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openPending)
            .addAction(
                R.drawable.ic_launcher_fg,
                if (dev.bleConnected || dev.bleConnecting) "Pause" else "Resume",
                togglePending
            )
            .build()
    }
}
