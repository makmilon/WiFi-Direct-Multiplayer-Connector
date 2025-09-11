package com.wifidirect.connector

import android.content.Context
import com.wifidirect.connector.data.ConnectionInfo
import com.wifidirect.connector.data.DeviceInfo
import com.wifidirect.connector.data.MessagePacket
import com.wifidirect.connector.listeners.ConnectionListener
import com.wifidirect.connector.listeners.DataListener
import com.wifidirect.connector.listeners.DiscoveryListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * High-level WiFi Direct connector with Firebase-like API for multiplayer games and apps.
 * Provides simple methods for creating rooms, joining games, and sending messages.
 */
class WiFiDirectConnector private constructor(context: Context) {

    private val wifiDirectManager = WiFiDirectManager.getInstance(context)
    private val fileTransferManager = FileTransferManager(context, wifiDirectManager)

    // State flows for reactive programming
    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<DeviceInfo>>(emptyList())
    val discoveredDevices: StateFlow<List<DeviceInfo>> = _discoveredDevices.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    // Listeners
    private var gameListener: GameListener? = null
    private var messageListener: MessageListener? = null

    companion object {
        @Volatile
        private var INSTANCE: WiFiDirectConnector? = null

        fun getInstance(context: Context): WiFiDirectConnector {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: WiFiDirectConnector(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    /**
     * Start hosting a game room. Other players can discover and join.
     */
    fun createRoom(roomName: String = "Game Room", listener: GameListener) {
        this.gameListener = listener
        _connectionState.value = ConnectionState.CREATING_ROOM

        startDiscovery(object : SimpleDiscoveryListener() {
            override fun onDevicesFound(devices: List<DeviceInfo>) {
                _discoveredDevices.value = devices
                listener.onRoomCreated(roomName)
                _connectionState.value = ConnectionState.HOSTING
            }

            override fun onError(error: String) {
                listener.onError("Failed to create room: $error")
                _connectionState.value = ConnectionState.DISCONNECTED
            }
        })
    }

    /**
     * Join an existing game room by connecting to a host device
     */
    fun joinRoom(hostDevice: DeviceInfo, listener: GameListener) {
        this.gameListener = listener
        _connectionState.value = ConnectionState.JOINING

        wifiDirectManager.connectToDevice(hostDevice, object : SimpleConnectionListener() {
            override fun onConnectionEstablished(connectionInfo: ConnectionInfo) {
                listener.onJoinedRoom()
                _connectionState.value = ConnectionState.CONNECTED
            }

            override fun onConnectionFailed(reason: String) {
                listener.onError("Failed to join room: $reason")
                _connectionState.value = ConnectionState.DISCONNECTED
            }
        })
    }

    /**
     * Discover available rooms (devices hosting games)
     */
    fun discoverRooms(listener: GameListener) {
        this.gameListener = listener

        startDiscovery(object : SimpleDiscoveryListener() {
            override fun onDiscoveryStarted() {
                listener.onSearchingForRooms()
            }

            override fun onDevicesFound(devices: List<DeviceInfo>) {
                _discoveredDevices.value = devices
                listener.onRoomsFound(devices)
            }

            override fun onError(error: String) {
                listener.onError("Room discovery failed: $error")
            }
        })
    }

    /**
     * Send a game message to connected players
     */
    fun sendGameMessage(message: GameMessage) {
        wifiDirectManager.sendData(message)
    }

    /**
     * Send raw data to connected players
     */
    fun sendData(data: Any) {
        wifiDirectManager.sendData(data)
    }

    /**
     * Set listener for incoming messages
     */
    fun setMessageListener(listener: MessageListener) {
        this.messageListener = listener

        wifiDirectManager.setDataListener(object : DataListener {
            override fun onDataSent(packet: MessagePacket) {
                listener.onMessageSent(packet)
            }

            override fun onDataSendFailed(reason: String) {
                listener.onMessageFailed("Send failed: $reason")
            }

            override fun onDataReceived(packet: MessagePacket) {
                // Check if this is a file transfer message and let FileTransferManager handle it
                if (fileTransferManager.handleFileTransferMessage(packet)) {
                    return
                }

                // Try to parse as GameMessage first
                packet.getData<GameMessage>()?.let { gameMessage ->
                    listener.onGameMessageReceived(gameMessage)
                } ?: run {
                    listener.onRawDataReceived(packet)
                }
            }

            override fun onDataReceiveFailed(reason: String) {
                listener.onMessageFailed("Receive failed: $reason")
            }
        })
    }

    /**
     * Leave current room and disconnect
     */
    fun leaveRoom() {
        wifiDirectManager.disconnect()
        gameListener?.onLeftRoom()
        _connectionState.value = ConnectionState.DISCONNECTED
    }

    /**
     * Stop discovering rooms
     */
    fun stopDiscovery() {
        wifiDirectManager.stopDiscovery()
        _isDiscovering.value = false
    }

    /**
     * Clean up resources
     */
    fun cleanup() {
        wifiDirectManager.cleanup()
        fileTransferManager.cleanup()
        INSTANCE = null
    }

    /**
     * Get the file transfer manager for file sharing operations
     */
    fun getFileTransferManager(): FileTransferManager {
        return fileTransferManager
    }

    // Helper methods
    private fun startDiscovery(listener: DiscoveryListener) {
        _isDiscovering.value = true
        wifiDirectManager.startDiscovery(object : DiscoveryListener by listener {
            override fun onDiscoveryStopped() {
                _isDiscovering.value = false
                listener.onDiscoveryStopped()
            }
        })
    }

    // Abstract implementations to reduce boilerplate
    private abstract class SimpleDiscoveryListener : DiscoveryListener {
        override fun onDiscoveryStarted() {}
        override fun onDiscoveryStopped() {}
        override fun onDevicesFound(devices: List<DeviceInfo>) {}
        override fun onWifiP2pStateChanged(isEnabled: Boolean) {}
        override fun onThisDeviceChanged(deviceInfo: DeviceInfo?) {}
        override fun onError(error: String) {}
    }

    private abstract class SimpleConnectionListener : ConnectionListener {
        override fun onConnectionInitiated() {}
        override fun onConnectionEstablished(connectionInfo: ConnectionInfo) {}
        override fun onDataChannelReady() {}
        override fun onConnectionFailed(reason: String) {}
        override fun onDisconnected() {}
    }
}

/**
 * Connection states for reactive UI updates
 */
enum class ConnectionState {
    DISCONNECTED,
    CREATING_ROOM,
    HOSTING,
    JOINING,
    CONNECTED
}

/**
 * High-level listener for game/room events
 */
interface GameListener {
    fun onRoomCreated(roomName: String)
    fun onJoinedRoom()
    fun onLeftRoom()
    fun onSearchingForRooms()
    fun onRoomsFound(rooms: List<DeviceInfo>)
    fun onPlayerJoined(player: DeviceInfo)
    fun onPlayerLeft(player: DeviceInfo)
    fun onError(error: String)
}

/**
 * Listener for message events
 */
interface MessageListener {
    fun onMessageSent(packet: MessagePacket)
    fun onGameMessageReceived(message: GameMessage)
    fun onRawDataReceived(packet: MessagePacket)
    fun onMessageFailed(reason: String)
}

/**
 * Structured message format for games
 */
data class GameMessage(
    val type: String,
    val playerId: String,
    val data: Map<String, Any>,
    val timestamp: Long = System.currentTimeMillis()
) {
    companion object {
        const val TYPE_PLAYER_ACTION = "player_action"
        const val TYPE_GAME_STATE = "game_state"
        const val TYPE_CHAT = "chat"
        const val TYPE_SYSTEM = "system"
    }
}