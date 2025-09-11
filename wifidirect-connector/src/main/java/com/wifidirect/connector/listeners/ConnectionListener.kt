package com.wifidirect.connector.listeners

import com.wifidirect.connector.data.ConnectionInfo

/**
 * Listener interface for connection events
 */
interface ConnectionListener {

    /**
     * Called when connection process is initiated
     */
    fun onConnectionInitiated()

    /**
     * Called when connection is successfully established
     */
    fun onConnectionEstablished(connectionInfo: ConnectionInfo)

    /**
     * Called when the data channel is ready for communication
     */
    fun onDataChannelReady()

    /**
     * Called when connection fails
     */
    fun onConnectionFailed(reason: String)

    /**
     * Called when device is disconnected
     */
    fun onDisconnected()
}