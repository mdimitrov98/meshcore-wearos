package com.meshcore.relay

import android.app.Application
import com.meshcore.relay.notify.NotificationFilterEngine

class MeshCoreApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationFilterEngine(this).ensureChannels()
    }
}
