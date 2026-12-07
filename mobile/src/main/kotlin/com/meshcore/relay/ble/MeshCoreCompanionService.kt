package com.meshcore.relay.ble

import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.content.Intent
import android.os.Build
import androidx.annotation.RequiresApi
import com.meshcore.relay.data.RelayRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@RequiresApi(Build.VERSION_CODES.S)
class MeshCoreCompanionService : CompanionDeviceService() {

    private val scope = CoroutineScope(Dispatchers.IO)

    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        ensureRelayStarted()
    }

    @Deprecated("Deprecated in API 33")
    override fun onDeviceAppeared(address: String) {
        ensureRelayStarted()
    }

    private fun ensureRelayStarted() {
        val repo = RelayRepository.getInstance(applicationContext)
        scope.launch {
            repo.ensureLoaded()
            if (repo.autoStartEnabled.value && repo.pairedAddress.value.isNotBlank()) {
                val intent = Intent(applicationContext, MeshCoreBleService::class.java).apply {
                    action = MeshCoreBleService.ACTION_START_RELAY
                }
                applicationContext.startForegroundService(intent)
            }
        }
    }
}
