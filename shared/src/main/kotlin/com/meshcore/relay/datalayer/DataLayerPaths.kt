package com.meshcore.relay.datalayer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

object DataLayerPaths {
    const val CAPABILITY_PHONE_RELAY = "meshcore_phone_relay"
    const val CAPABILITY_WATCH_APP = "meshcore_watch_app"

    // DataClient synced paths (Phone -> Watch)
    const val DATA_SNAPSHOT = "/meshcore/state/snapshot"
    const val DATA_FILTERS = "/meshcore/state/filters"
    const val KEY_PAYLOAD_GZ = "payload_gz"
    const val KEY_PAYLOAD_JSON = "payload_json"
    const val KEY_UPDATED_AT = "updated_at"

    // MessageClient RPC paths (Watch -> Phone)
    const val CMD_SYNC_NOW = "/meshcore/cmd/sync_now"
    const val CMD_SEND_DM = "/meshcore/cmd/send_dm"
    const val CMD_SEND_CHANNEL = "/meshcore/cmd/send_channel"
    const val CMD_SEND_ADVERT = "/meshcore/cmd/send_advert"
    const val CMD_MARK_READ = "/meshcore/cmd/mark_read"
    const val CMD_REPEATER_LOGIN = "/meshcore/cmd/repeater_login"
    const val CMD_REPEATER_STATUS = "/meshcore/cmd/repeater_status"
    const val CMD_REPEATER_NEIGHBOURS = "/meshcore/cmd/repeater_neighbours"
    const val CMD_REPEATER_CLI = "/meshcore/cmd/repeater_cli"
    const val CMD_PIN_REPEATER = "/meshcore/cmd/pin_repeater"
    const val CMD_UPDATE_FILTERS = "/meshcore/cmd/update_filters"
    const val CMD_SET_TX_POWER = "/meshcore/cmd/set_tx_power"
    const val CMD_RECONNECT_BLE = "/meshcore/cmd/reconnect_ble"
    const val CMD_MUTE_CONVERSATION = "/meshcore/cmd/mute_conversation"

    // MessageClient instant events (Phone -> Watch)
    const val EVENT_NEW_MESSAGE = "/meshcore/event/new_message"
    const val EVENT_CONNECTION_ALERT = "/meshcore/event/connection_alert"
    const val EVENT_SNAPSHOT_SYNC = "/meshcore/event/snapshot_sync"
    const val EVENT_FILTERS_SYNC = "/meshcore/event/filters_sync"
}

object DataCompression {
    fun gzip(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        return out.toByteArray()
    }

    fun gunzip(bytes: ByteArray): String {
        GZIPInputStream(ByteArrayInputStream(bytes)).use { gz ->
            return gz.readBytes().toString(Charsets.UTF_8)
        }
    }
}
