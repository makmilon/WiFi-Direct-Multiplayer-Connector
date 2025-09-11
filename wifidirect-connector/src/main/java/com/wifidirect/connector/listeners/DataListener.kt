package com.wifidirect.connector.listeners

import com.wifidirect.connector.data.MessagePacket

/**
 * Listener interface for data transmission events
 */
interface DataListener {

    /**
     * Called when data is successfully sent
     */
    fun onDataSent(packet: MessagePacket)

    /**
     * Called when data sending fails
     */
    fun onDataSendFailed(reason: String)

    /**
     * Called when data is received
     */
    fun onDataReceived(packet: MessagePacket)

    /**
     * Called when data receiving fails
     */
    fun onDataReceiveFailed(reason: String)
}