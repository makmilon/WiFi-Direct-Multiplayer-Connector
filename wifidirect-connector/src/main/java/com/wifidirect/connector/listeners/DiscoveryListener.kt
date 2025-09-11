package com.wifidirect.connector.listeners

import com.wifidirect.connector.data.DeviceInfo

/**
 * Listener interface for device discovery events
 */
interface DiscoveryListener {

    /**
     * Called when discovery starts successfully
     */
    fun onDiscoveryStarted()

    /**
     * Called when discovery stops
     */
    fun onDiscoveryStopped()

    /**
     * Called when devices are found or the device list changes
     */
    fun onDevicesFound(devices: List<DeviceInfo>)

    /**
     * Called when WiFi P2P state changes (enabled/disabled)
     */
    fun onWifiP2pStateChanged(isEnabled: Boolean)

    /**
     * Called when this device information changes
     */
    fun onThisDeviceChanged(deviceInfo: DeviceInfo?)

    /**
     * Called when an error occurs during discovery
     */
    fun onError(error: String)
}