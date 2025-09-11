package com.wifidirect.connector.data

/**
 * Information about the current WiFi Direct connection
 */
data class ConnectionInfo(
    val isGroupOwner: Boolean,
    val groupOwnerAddress: String,
    val localDevice: DeviceInfo?
)