package com.meshcore.relay.ble

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.meshcore.relay.data.RelayRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val repo = RelayRepository.getInstance(context)
                    repo.ensureLoaded()
                    if (repo.autoStartEnabled.value && repo.pairedAddress.value.isNotBlank()) {
                        val svcIntent = Intent(context, MeshCoreBleService::class.java).apply {
                            this.action = MeshCoreBleService.ACTION_START_RELAY
                        }
                        context.startForegroundService(svcIntent)
                    }
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
