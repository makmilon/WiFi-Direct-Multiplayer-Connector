package com.wifidirect.connector.data

import android.net.wifi.p2p.WifiP2pDevice

/**
 * Represents a WiFi Direct device with simplified information
 */
data class DeviceInfo(
    val address: String,
    val name: String,
    val status: DeviceStatus,
    val isGroupOwner: Boolean = false,
    val isServiceDiscoveryCapable: Boolean = false
) {
    companion object {
        fun fromWifiP2pDevice(device: WifiP2pDevice): DeviceInfo {
            return DeviceInfo(
                address = device.deviceAddress,
                name = device.deviceName.takeIf { it.isNotBlank() } ?: "Unknown Device",
                status = DeviceStatus.fromWifiP2pStatus(device.status),
                isGroupOwner = device.isGroupOwner,
                isServiceDiscoveryCapable = device.isServiceDiscoveryCapable
            )
        }
    }
}

/**
 * Device connection status
 */
enum class DeviceStatus {
    AVAILABLE,
    INVITED,
    CONNECTED,
    FAILED,
    UNAVAILABLE;

    companion object {
        fun fromWifiP2pStatus(status: Int): DeviceStatus {
            return when (status) {
                WifiP2pDevice.AVAILABLE -> AVAILABLE
                WifiP2pDevice.INVITED -> INVITED
                WifiP2pDevice.CONNECTED -> CONNECTED
                WifiP2pDevice.FAILED -> FAILED
                WifiP2pDevice.UNAVAILABLE -> UNAVAILABLE
                else -> UNAVAILABLE
            }
        }
    }
}