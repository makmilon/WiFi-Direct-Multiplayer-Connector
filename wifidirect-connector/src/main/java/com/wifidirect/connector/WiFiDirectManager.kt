package com.wifidirect.connector

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.*
import android.os.Build
import androidx.core.content.ContextCompat
import com.wifidirect.connector.data.ConnectionInfo
import com.wifidirect.connector.data.DeviceInfo
import com.wifidirect.connector.data.MessagePacket
import com.wifidirect.connector.listeners.ConnectionListener
import com.wifidirect.connector.listeners.DataListener
import com.wifidirect.connector.listeners.DiscoveryListener
import kotlinx.coroutines.*
import java.io.*
import java.net.*
import kotlin.coroutines.CoroutineContext

/**
 * Main class for WiFi Direct operations. Provides a simple API similar to Firebase
 * for peer-to-peer connections, device discovery, and data transfer.
 */
class WiFiDirectManager private constructor(
    private val context: Context
) : CoroutineScope {

    private val job = SupervisorJob()
    override val coroutineContext: CoroutineContext = Dispatchers.Main + job

    private val wifiP2pManager: WifiP2pManager by lazy {
        context.getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
    }

    private val channel: WifiP2pManager.Channel by lazy {
        wifiP2pManager.initialize(context, context.mainLooper, null)
    }

    private var discoveryListener: DiscoveryListener? = null
    private var connectionListener: ConnectionListener? = null
    private var dataListener: DataListener? = null

    private val discoveredDevices = mutableListOf<WifiP2pDevice>()
    private var isDiscovering = false
    private var isConnected = false
    private var currentConnection: ConnectionInfo? = null

    // Socket management
    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private var isHost = false

    companion object {
        private const val SERVER_PORT = 8888

        @Volatile
        private var INSTANCE: WiFiDirectManager? = null

        fun getInstance(context: Context): WiFiDirectManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: WiFiDirectManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val wifiP2pReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    val isEnabled = state == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    discoveryListener?.onWifiP2pStateChanged(isEnabled)
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    requestPeers()
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val networkInfo = intent.getParcelableExtra<android.net.NetworkInfo>(
                        WifiP2pManager.EXTRA_NETWORK_INFO
                    )
                    if (networkInfo?.isConnected == true) {
                        requestConnectionInfo()
                    } else {
                        handleDisconnection()
                    }
                }

                WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {
                    val device = intent.getParcelableExtra<WifiP2pDevice>(
                        WifiP2pManager.EXTRA_WIFI_P2P_DEVICE
                    )
                    discoveryListener?.onThisDeviceChanged(device?.let {
                        DeviceInfo.fromWifiP2pDevice(
                            it
                        )
                    })
                }
            }
        }
    }

    /**
     * Start discovering nearby WiFi Direct devices
     */
    @SuppressLint("MissingPermission")
    fun startDiscovery(listener: DiscoveryListener) {
        this.discoveryListener = listener

        if (!hasRequiredPermissions()) {
            listener.onError("Required permissions not granted")
            return
        }

        registerReceiver()

        wifiP2pManager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                isDiscovering = true
                listener.onDiscoveryStarted()
            }

            override fun onFailure(reason: Int) {
                isDiscovering = false
                listener.onError("Discovery failed: ${getErrorMessage(reason)}")
            }
        })
    }

    /**
     * Stop device discovery
     */
    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        if (!isDiscovering) return

        wifiP2pManager.stopPeerDiscovery(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                isDiscovering = false
                discoveryListener?.onDiscoveryStopped()
            }

            override fun onFailure(reason: Int) {}
        })
    }

    /**
     * Connect to a discovered device
     */
    @SuppressLint("MissingPermission")
    fun connectToDevice(deviceInfo: DeviceInfo, listener: ConnectionListener) {
        this.connectionListener = listener

        if (!hasRequiredPermissions()) {
            listener.onConnectionFailed("Required permissions not granted")
            return
        }

        val config = WifiP2pConfig().apply {
            deviceAddress = deviceInfo.address
            wps.setup = WpsInfo.PBC
        }

        wifiP2pManager.connect(channel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                listener.onConnectionInitiated()
            }

            override fun onFailure(reason: Int) {
                listener.onConnectionFailed("Connection failed: ${getErrorMessage(reason)}")
            }
        })
    }

    /**
     * Disconnect from current connection
     */
    fun disconnect() {
        launch {
            try {
                serverSocket?.close()
                clientSocket?.close()

                wifiP2pManager.removeGroup(channel, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        handleDisconnection()
                    }

                    override fun onFailure(reason: Int) {
                        handleDisconnection()
                    }
                })
            } catch (e: Exception) {
                handleDisconnection()
            }
        }
    }

    /**
     * Send data to connected peer
     */
    fun sendData(data: Any) {
        if (!isConnected || clientSocket?.isConnected != true) {
            dataListener?.onDataSendFailed("Not connected to any device")
            return
        }

        launch(Dispatchers.IO) {
            try {
                val packet = MessagePacket.create(data)
                val outputStream = clientSocket?.getOutputStream()
                val writer = PrintWriter(outputStream, true)
                writer.println(packet.toJson())

                withContext(Dispatchers.Main) {
                    dataListener?.onDataSent(packet)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    dataListener?.onDataSendFailed("Failed to send data: ${e.message}")
                }
            }
        }
    }

    /**
     * Set listener for data events
     */
    fun setDataListener(listener: DataListener) {
        this.dataListener = listener
    }

    /**
     * Get list of discovered devices
     */
    fun getDiscoveredDevices(): List<DeviceInfo> {
        return discoveredDevices.map { DeviceInfo.fromWifiP2pDevice(it) }
    }

    /**
     * Check if currently connected to a device
     */
    fun isConnected(): Boolean = isConnected

    /**
     * Get current connection information
     */
    fun getCurrentConnection(): ConnectionInfo? = currentConnection

    /**
     * Release resources and cleanup
     */
    fun cleanup() {
        stopDiscovery()
        disconnect()
        unregisterReceiver()
        job.cancel()
        INSTANCE = null
    }

    // Private methods

    @SuppressLint("MissingPermission")
    private fun requestPeers() {
        wifiP2pManager.requestPeers(channel) { peerList ->
            discoveredDevices.clear()
            discoveredDevices.addAll(peerList.deviceList)

            val devices = discoveredDevices.map { DeviceInfo.fromWifiP2pDevice(it) }
            discoveryListener?.onDevicesFound(devices)
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestConnectionInfo() {
        wifiP2pManager.requestConnectionInfo(channel) { info ->
            if (info?.groupFormed == true) {
                isConnected = true
                isHost = info.isGroupOwner

                val connectionInfo = ConnectionInfo(
                    isGroupOwner = info.isGroupOwner,
                    groupOwnerAddress = info.groupOwnerAddress?.hostAddress ?: "",
                    localDevice = null // Will be set when we get device info
                )
                currentConnection = connectionInfo

                connectionListener?.onConnectionEstablished(connectionInfo)

                // Start socket connection
                if (isHost) {
                    startServer()
                } else {
                    connectToServer(info.groupOwnerAddress)
                }
            }
        }
    }

    private fun startServer() {
        launch(Dispatchers.IO) {
            try {
                serverSocket = ServerSocket(SERVER_PORT)
                clientSocket = serverSocket?.accept()

                withContext(Dispatchers.Main) {
                    connectionListener?.onDataChannelReady()
                    startListeningForData()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    connectionListener?.onConnectionFailed("Server setup failed: ${e.message}")
                }
            }
        }
    }

    private fun connectToServer(serverAddress: InetAddress) {
        launch(Dispatchers.IO) {
            try {
                clientSocket = Socket()
                clientSocket?.connect(InetSocketAddress(serverAddress, SERVER_PORT), 5000)

                withContext(Dispatchers.Main) {
                    connectionListener?.onDataChannelReady()
                    startListeningForData()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    connectionListener?.onConnectionFailed("Client connection failed: ${e.message}")
                }
            }
        }
    }

    private fun startListeningForData() {
        launch(Dispatchers.IO) {
            try {
                val inputStream = clientSocket?.getInputStream()
                val reader = BufferedReader(InputStreamReader(inputStream))

                while (isConnected && clientSocket?.isConnected == true) {
                    val receivedData = reader.readLine()
                    if (receivedData != null) {
                        val packet = MessagePacket.fromJson(receivedData)

                        withContext(Dispatchers.Main) {
                            dataListener?.onDataReceived(packet)
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (isConnected) {
                        dataListener?.onDataReceiveFailed("Data listening failed: ${e.message}")
                    }
                }
            }
        }
    }

    private fun handleDisconnection() {
        isConnected = false
        currentConnection = null

        try {
            serverSocket?.close()
            clientSocket?.close()
        } catch (e: Exception) {
        }

        serverSocket = null
        clientSocket = null

        connectionListener?.onDisconnected()
    }

    private fun registerReceiver() {
        val intentFilter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }
        context.registerReceiver(wifiP2pReceiver, intentFilter)
    }

    private fun unregisterReceiver() {
        try {
            context.unregisterReceiver(wifiP2pReceiver)
        } catch (e: Exception) {
        }
    }

    private fun hasRequiredPermissions(): Boolean {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_WIFI_STATE,
            Manifest.permission.CHANGE_WIFI_STATE,
            Manifest.permission.INTERNET
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        return permissions.all { permission ->
            ContextCompat.checkSelfPermission(
                context,
                permission
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun getErrorMessage(reason: Int): String {
        return when (reason) {
            WifiP2pManager.ERROR -> "Internal error"
            WifiP2pManager.P2P_UNSUPPORTED -> "P2P unsupported on this device"
            WifiP2pManager.BUSY -> "System busy"
            else -> "Unknown error ($reason)"
        }
    }
}