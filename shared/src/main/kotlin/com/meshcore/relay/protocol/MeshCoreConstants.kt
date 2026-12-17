package com.meshcore.relay.protocol

object MeshCoreConstants {
    const val SUPPORTED_PROTOCOL_VERSION = 3

    const val BLE_SERVICE_UUID = "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
    const val BLE_CHAR_RX_UUID = "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"
    const val BLE_CHAR_TX_UUID = "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"
    const val BLE_CCCD_UUID = "00002902-0000-1000-8000-00805F9B34FB"

    const val MAX_TEXT_CHARS = 133

    object Command {
        const val APP_START = 0x01
        const val SEND_TXT_MSG = 0x02
        const val SEND_CHANNEL_TXT_MSG = 0x03
        const val GET_CONTACTS = 0x04
        const val GET_DEVICE_TIME = 0x05
        const val SET_DEVICE_TIME = 0x06
        const val SEND_SELF_ADVERT = 0x07
        const val SET_ADVERT_NAME = 0x08
        const val ADD_UPDATE_CONTACT = 0x09
        const val SYNC_NEXT_MESSAGE = 0x0A
        const val SET_RADIO_PARAMS = 0x0B
        const val SET_TX_POWER = 0x0C
        const val RESET_PATH = 0x0D
        const val REMOVE_CONTACT = 0x0F
        const val REBOOT = 0x13
        const val GET_BATT_AND_STORAGE = 0x14
        const val DEVICE_QUERY = 0x16
        const val SEND_LOGIN = 0x1A
        const val SEND_STATUS_REQ = 0x1B
        const val GET_CHANNEL = 0x1F
        const val SET_CHANNEL = 0x20
        const val SEND_TRACE_PATH = 0x24
        const val SEND_TELEMETRY_REQ = 0x27
        const val SEND_BINARY_REQ = 0x32
        const val GET_STATS = 0x38
    }

    object Response {
        const val OK = 0x00
        const val ERR = 0x01
        const val CONTACTS_START = 0x02
        const val CONTACT = 0x03
        const val END_OF_CONTACTS = 0x04
        const val SELF_INFO = 0x05
        const val SENT = 0x06
        const val CONTACT_MSG_RECV = 0x07
        const val CHANNEL_MSG_RECV = 0x08
        const val CURR_TIME = 0x09
        const val NO_MORE_MESSAGES = 0x0A
        const val EXPORT_CONTACT = 0x0B
        const val BATT_AND_STORAGE = 0x0C
        const val DEVICE_INFO = 0x0D
        const val PRIVATE_KEY = 0x0E
        const val DISABLED = 0x0F
        const val CONTACT_MSG_RECV_V3 = 0x10
        const val CHANNEL_MSG_RECV_V3 = 0x11
        const val CHANNEL_INFO = 0x12
        const val STATS = 0x18
        const val CHANNEL_DATA_RECV = 0x1B
    }

    object Push {
        const val ADVERT = 0x80
        const val PATH_UPDATED = 0x81
        const val SEND_CONFIRMED = 0x82
        const val MSG_WAITING = 0x83
        const val RAW_DATA = 0x84
        const val LOGIN_SUCCESS = 0x85
        const val LOGIN_FAIL = 0x86
        const val STATUS_RESPONSE = 0x87
        const val LOG_RX_DATA = 0x88
        const val TRACE_DATA = 0x89
        const val NEW_ADVERT = 0x8A
        const val TELEMETRY_RESPONSE = 0x8B
        const val BINARY_RESPONSE = 0x8C
        const val CONTROL_DATA = 0x8E
        const val CONTACT_DELETED = 0x8F
        const val CONTACTS_FULL = 0x90
    }

    object ContactFlags {
        const val FAVOURITE = 0x01
    }

    object AdvType {
        const val NONE = 0
        const val CHAT = 1
        const val REPEATER = 2
        const val ROOM = 3
    }

    object SelfAdvertType {
        const val ZERO_HOP = 0
        const val FLOOD = 1
    }

    object TxtType {
        const val PLAIN = 0
        const val CLI_DATA = 1
        const val SIGNED_PLAIN = 2
    }

    object BinaryReqType {
        const val GET_TELEMETRY_DATA = 0x03
        const val GET_AVG_MIN_MAX = 0x04
        const val GET_ACCESS_LIST = 0x05
        const val GET_NEIGHBOURS = 0x06
    }

    object StatsType {
        const val CORE = 0
        const val RADIO = 1
        const val PACKETS = 2
    }
}
