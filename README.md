# WiFi Direct Multiplayer Connector

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)
[![Android](https://img.shields.io/badge/Platform-Android-green.svg)](https://developer.android.com)
[![API](https://img.shields.io/badge/API-24%2B-brightgreen.svg?style=flat)](https://android-arsenal.com/api?level=24)
[![Language](https://img.shields.io/badge/Language-Kotlin-blue.svg)](https://kotlinlang.org)
[![JitPack](https://img.shields.io/badge/JitPack-Ready-brightgreen.svg)](https://jitpack.io/#makmilon/WiFiDirectMultiplayerConnector)
[![Stars](https://img.shields.io/github/stars/makmilon/WiFiDirectMultiplayerConnector?style=social)](https://github.com/makmilon/WiFiDirectMultiplayerConnector/stargazers)

> **Make offline multiplayer as easy as Firebase! No internet? No problem!**

A **Firebase-inspired** wrapper library that transforms Android's complex WiFi Direct API into
simple, intuitive methods for creating **offline multiplayer games** and **P2P file sharing apps**.

*Create rooms, join games, and share files - all without internet!*

## **WiFi Direct: Before vs After**

| **Before (Native API)**           | **After (This Library)**                     |
|-----------------------------------|----------------------------------------------|
| 200+ lines to connect two devices | `wifiConnector.joinRoom(device, listener)`   |
| Complex permission handling       | `PermissionsHelper.requestPermissions(this)` |
| Manual broadcast receivers        | Reactive StateFlow updates                   |
| No file transfer solution         | Built-in `FileTransferManager`               |
| Callback hell                     | Clean, Firebase-like API                     |

## **Perfect For**

- **Offline Multiplayer Games** - Card games, board games, party games
- **File Sharing Apps** - Share photos/videos without cloud storage
- **Local Chat Apps** - Messaging when internet is down
- **Educational Apps** - Classroom collaboration without WiFi
- **Event Apps** - Conferences, festivals, remote locations
- **Emergency Apps** - Communication during disasters

## Why This Library?

Developing offline multiplayer games and P2P apps on Android is **hard**. The native
`WifiP2pManager` API is complex, verbose, and requires handling many edge cases. This library
provides:

**Firebase-like simplicity** for offline multiplayer
**Automatic device discovery** and connection management
**Built-in messaging system** for JSON, text, and binary data
**File transfer** with progress tracking
**Permission handling** across Android versions
**Reactive UI support** with Kotlin StateFlow
**Comprehensive error handling**

## Installation

### Option 1: Clone and Include Locally

```bash
# Clone the repository
git clone https://github.com/makmilon/WiFiDirectMultiplayerConnector.git
```

Add to your `settings.gradle.kts`:
```kotlin
include(":wifidirect-connector")
project(":wifidirect-connector").projectDir = File("../WiFiDirectMultiplayerConnector/wifidirect-connector")
```

Add to your app's `build.gradle.kts`:
```kotlin
dependencies {
    implementation(project(":wifidirect-connector"))
}
```

### Option 2: JitPack (Available after GitHub publish)

Add JitPack repository to your root `build.gradle.kts`:
```kotlin
allprojects {
    repositories {
        maven { url = uri("https://jitpack.io") }
    }
}
```

Add dependency to your app's `build.gradle.kts`:
```kotlin
dependencies {
    implementation("com.github.makmilon:WiFiDirectMultiplayerConnector:1.0.0")
}
```

> **Note**: Replace `YOUR_USERNAME` with your actual GitHub username after publishing to GitHub.

## Features

**Simple Multiplayer API** - Create and join game rooms with just a few lines of code  
**Device Discovery** - Automatic discovery of nearby devices hosting games  
**Message Broadcasting** - Send JSON, text, or binary data between connected devices  
**File Transfer** - Transfer files with progress tracking and resume capability  
**Permissions Helper** - Simplified permission handling across Android versions  
**Reactive Programming** - StateFlow support for reactive UI updates  
**Error Handling** - Comprehensive error handling and retry mechanisms

## Quick Start

### 1. Add Permissions

Add required permissions to your `AndroidManifest.xml`:

```xml
<uses-permission android:name="android.permission.ACCESS_WIFI_STATE" />
<uses-permission android:name="android.permission.CHANGE_WIFI_STATE" />
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />
<uses-permission android:name="android.permission.NEARBY_WIFI_DEVICES" />

<uses-feature android:name="android.hardware.wifi.direct" android:required="true" />
```

### 2. Request Permissions

Use the built-in permissions helper:

```kotlin
class MainActivity : AppCompatActivity() {
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Check and request permissions
        if (!PermissionsHelper.arePermissionsGranted(this)) {
            PermissionsHelper.requestPermissions(this)
        } else {
            initializeWiFiDirect()
        }
    }
    
    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        PermissionsHelper.handlePermissionResult(
            requestCode, permissions, grantResults,
            object : SimplePermissionListener() {
                override fun onPermissionsGranted() {
                    initializeWiFiDirect()
                }
            }
        )
    }
}
```

### 3. Create a Game Room (Host)

```kotlin
class GameActivity : AppCompatActivity() {
    
    private val wifiConnector by lazy { WiFiDirectConnector.getInstance(this) }
    
    private fun hostGame() {
        wifiConnector.createRoom("My Awesome Game", object : GameListener {
            override fun onRoomCreated(roomName: String) {
                // Room created successfully
                showStatus("Room created! Waiting for players...")
            }
            
            override fun onPlayerJoined(player: DeviceInfo) {
                showStatus("Player joined: ${player.name}")
            }
            
            override fun onError(error: String) {
                showError("Failed to create room: $error")
            }
            
            // Implement other methods...
            override fun onJoinedRoom() {}
            override fun onLeftRoom() {}
            override fun onSearchingForRooms() {}
            override fun onRoomsFound(rooms: List<DeviceInfo>) {}
            override fun onPlayerLeft(player: DeviceInfo) {}
        })
    }
}
```

### 4. Join a Game Room (Client)

```kotlin
private fun joinGame() {
    // First, discover available rooms
    wifiConnector.discoverRooms(object : GameListener {
        override fun onRoomsFound(rooms: List<DeviceInfo>) {
            // Show available rooms to user
            showAvailableRooms(rooms)
        }
        
        override fun onSearchingForRooms() {
            showStatus("Searching for games...")
        }
        
        // Implement other methods...
        override fun onRoomCreated(roomName: String) {}
        override fun onJoinedRoom() {}
        override fun onLeftRoom() {}
        override fun onPlayerJoined(player: DeviceInfo) {}
        override fun onPlayerLeft(player: DeviceInfo) {}
        override fun onError(error: String) {}
    })
}

private fun joinSpecificRoom(hostDevice: DeviceInfo) {
    wifiConnector.joinRoom(hostDevice, object : GameListener {
        override fun onJoinedRoom() {
            showStatus("Successfully joined the game!")
        }
        
        override fun onError(error: String) {
            showError("Failed to join: $error")
        }
        
        // Implement other methods...
        override fun onRoomCreated(roomName: String) {}
        override fun onLeftRoom() {}
        override fun onSearchingForRooms() {}
        override fun onRoomsFound(rooms: List<DeviceInfo>) {}
        override fun onPlayerJoined(player: DeviceInfo) {}
        override fun onPlayerLeft(player: DeviceInfo) {}
    })
}
```

### 5. Send and Receive Messages

```kotlin
import com.wifidirect.connector.MessageListener
import com.wifidirect.connector.GameMessage
import com.wifidirect.connector.data.MessagePacket

private fun setupMessaging() {
    wifiConnector.setMessageListener(object : MessageListener {
        override fun onGameMessageReceived(message: GameMessage) {
            when (message.type) {
                GameMessage.TYPE_PLAYER_ACTION -> {
                    handlePlayerAction(message.data)
                }
                GameMessage.TYPE_CHAT -> {
                    showChatMessage(message.data["text"] as String)
                }
                GameMessage.TYPE_GAME_STATE -> {
                    updateGameState(message.data)
                }
            }
        }
        
        override fun onMessageSent(packet: MessagePacket) {
            // Message sent successfully
        }
        
        override fun onRawDataReceived(packet: MessagePacket) {
            // Handle raw data if needed
        }
        
        override fun onMessageFailed(reason: String) {
            showError("Message failed: $reason")
        }
    })
}

private fun sendPlayerAction(action: String, data: Map<String, Any>) {
    val gameMessage = GameMessage(
        type = GameMessage.TYPE_PLAYER_ACTION,
        playerId = getPlayerId(),
        data = mapOf(
            "action" to action,
            "details" to data
        )
    )
    
    wifiConnector.sendGameMessage(gameMessage)
}

private fun sendChatMessage(text: String) {
    val chatMessage = GameMessage(
        type = GameMessage.TYPE_CHAT,
        playerId = getPlayerId(),
        data = mapOf("text" to text)
    )
    
    wifiConnector.sendGameMessage(chatMessage)
}

## Advanced Features

### File Transfer

Send files between connected devices:

```kotlin
import com.wifidirect.connector.FileTransferManager
import com.wifidirect.connector.WiFiDirectManager
import com.wifidirect.connector.listeners.FileTransferListener
import com.wifidirect.connector.data.FileInfo
import android.os.Environment
import java.io.File

class FileTransferActivity : AppCompatActivity() {
    
    private lateinit var fileTransferManager: FileTransferManager
    
    private fun setupFileTransfer() {
        val wifiManager = WiFiDirectManager.getInstance(this)
        fileTransferManager = FileTransferManager(this, wifiManager)
        
        fileTransferManager.initialize(object : FileTransferListener {
            override fun onTransferStarted(transferId: String, fileInfo: FileInfo) {
                showProgress("Sending ${fileInfo.name}...")
            }
            
            override fun onTransferProgress(transferId: String, bytesTransferred: Long, totalBytes: Long) {
                val progress = (bytesTransferred * 100 / totalBytes).toInt()
                updateProgress(progress)
            }
            
            override fun onTransferCompleted(transferId: String, file: File?) {
                showSuccess("File transferred successfully!")
            }
            
            override fun onTransferFailed(transferId: String, reason: String) {
                showError("Transfer failed: $reason")
            }
            
            override fun onFileReceiveRequested(transferId: String, fileInfo: FileInfo) {
                // Show dialog to accept/reject file
                showFileReceiveDialog(transferId, fileInfo)
            }
        })
    }
    
    private fun sendFile(file: File) {
        fileTransferManager.sendFile(file, object : FileTransferListener {
            override fun onTransferStarted(transferId: String, fileInfo: FileInfo) {
                // Transfer started
            }
            
            override fun onTransferProgress(transferId: String, bytesTransferred: Long, totalBytes: Long) {
                val progress = (bytesTransferred * 100 / totalBytes).toInt()
                updateProgress(progress)
            }
            
            override fun onTransferCompleted(transferId: String, file: File?) {
                showSuccess("File transferred successfully!")
            }
            
            override fun onTransferFailed(transferId: String, reason: String) {
                showError("Transfer failed: $reason")
            }
            
            override fun onFileReceiveRequested(transferId: String, fileInfo: FileInfo) {
                // Handle file receive request
            }
        })
    }
    
    private fun acceptFile(transferId: String) {
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        fileTransferManager.acceptFileTransfer(transferId, downloadsDir)
    }
}

### Reactive UI with StateFlow

Use StateFlow for reactive UI updates:

```kotlin
import com.wifidirect.connector.WiFiDirectConnector
import com.wifidirect.connector.ConnectionState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

class GameViewModel : ViewModel() {
    
    private val wifiConnector = WiFiDirectConnector.getInstance(context)
    
    val connectionState = wifiConnector.connectionState
    val discoveredDevices = wifiConnector.discoveredDevices
    val isDiscovering = wifiConnector.isDiscovering
    
    fun observeConnection() {
        viewModelScope.launch {
            connectionState.collect { state ->
                when (state) {
                    ConnectionState.DISCONNECTED -> showDisconnected()
                    ConnectionState.CREATING_ROOM -> showCreatingRoom()
                    ConnectionState.HOSTING -> showHosting()
                    ConnectionState.JOINING -> showJoining()
                    ConnectionState.CONNECTED -> showConnected()
                }
            }
        }
    }
}

// In your Activity/Fragment
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class GameFragment : Fragment() {
    
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        // Observe discovered devices
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.discoveredDevices.collect { devices ->
                devicesAdapter.updateDevices(devices)
            }
        }
        
        // Observe connection state
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.connectionState.collect { state ->
                updateConnectionUI(state)
            }
        }
    }
}

### Low-Level API

For more control, use the lower-level WiFiDirectManager:

```kotlin
import com.wifidirect.connector.WiFiDirectManager
import com.wifidirect.connector.listeners.DiscoveryListener
import com.wifidirect.connector.listeners.ConnectionListener
import com.wifidirect.connector.listeners.DataListener
import com.wifidirect.connector.data.DeviceInfo
import com.wifidirect.connector.data.ConnectionInfo
import com.wifidirect.connector.data.MessagePacket
import com.wifidirect.connector.data.DataType

class AdvancedGameActivity : AppCompatActivity() {
    
    private val wifiDirectManager by lazy { WiFiDirectManager.getInstance(this) }
    
    private fun startAdvancedDiscovery() {
        wifiDirectManager.startDiscovery(object : DiscoveryListener {
            override fun onDiscoveryStarted() {
                // Discovery started
            }
            
            override fun onDevicesFound(devices: List<DeviceInfo>) {
                // Process discovered devices
            }
            
            override fun onWifiP2pStateChanged(isEnabled: Boolean) {
                if (!isEnabled) {
                    promptEnableWifi()
                }
            }
            
            override fun onThisDeviceChanged(deviceInfo: DeviceInfo?) {
                // Your device info changed
            }
            
            override fun onError(error: String) {
                handleDiscoveryError(error)
            }
            
            override fun onDiscoveryStopped() {
                // Discovery stopped
            }
        })
    }
    
    private fun connectToDevice(device: DeviceInfo) {
        wifiDirectManager.connectToDevice(device, object : ConnectionListener {
            override fun onConnectionInitiated() {
                showStatus("Connecting...")
            }
            
            override fun onConnectionEstablished(connectionInfo: ConnectionInfo) {
                showStatus("Connected!")
                setupDataChannel()
            }
            
            override fun onDataChannelReady() {
                showStatus("Ready to send data")
            }
            
            override fun onConnectionFailed(reason: String) {
                showError("Connection failed: $reason")
            }
            
            override fun onDisconnected() {
                showStatus("Disconnected")
            }
        })
    }
    
    private fun setupDataChannel() {
        wifiDirectManager.setDataListener(object : DataListener {
            override fun onDataSent(packet: MessagePacket) {
                // Data sent successfully
            }
            
            override fun onDataReceived(packet: MessagePacket) {
                // Process received data
                when (packet.type) {
                    DataType.JSON -> {
                        val jsonData = packet.getData<Map<String, Any>>()
                        processJsonData(jsonData)
                    }
                    DataType.TEXT -> {
                        val text = packet.getData<String>()
                        processTextMessage(text)
                    }
                    DataType.BINARY -> {
                        val bytes = packet.getData<ByteArray>()
                        processBinaryData(bytes)
                    }
                }
            }
            
            override fun onDataSendFailed(reason: String) {
                showError("Send failed: $reason")
            }
            
            override fun onDataReceiveFailed(reason: String) {
                showError("Receive failed: $reason")
            }
        })
    }
}

## API Reference

### WiFiDirectConnector

Main high-level API for game development:

- `createRoom(roomName, listener)` - Host a game room
- `joinRoom(hostDevice, listener)` - Join an existing room
- `discoverRooms(listener)` - Find available rooms
- `sendGameMessage(message)` - Send structured game message
- `sendData(data)` - Send raw data
- `setMessageListener(listener)` - Listen for incoming messages
- `leaveRoom()` - Leave current room
- `cleanup()` - Clean up resources

### WiFiDirectManager

Lower-level API for advanced use cases:

- `startDiscovery(listener)` - Start device discovery
- `stopDiscovery()` - Stop device discovery
- `connectToDevice(device, listener)` - Connect to specific device
- `disconnect()` - Disconnect from current connection
- `sendData(data)` - Send data to connected peer
- `setDataListener(listener)` - Listen for data events

### FileTransferManager

File transfer functionality:

- `sendFile(file, listener)` - Send a file
- `acceptFileTransfer(transferId, destinationDir)` - Accept incoming file
- `rejectFileTransfer(transferId, reason)` - Reject incoming file
- `cancelTransfer(transferId)` - Cancel ongoing transfer
- `getActiveTransfers()` - Get progress of active transfers

### PermissionsHelper

Permission management utilities:

- `arePermissionsGranted(context)` - Check if permissions are granted
- `requestPermissions(activity)` - Request required permissions
- `handlePermissionResult(...)` - Handle permission request results
- `isWifiDirectSupported(context)` - Check device compatibility

## Best Practices

1. **Always check permissions** before starting WiFi Direct operations
2. **Handle connection failures gracefully** and provide retry mechanisms
3. **Clean up resources** when activities are destroyed
4. **Use structured messages** (GameMessage) for game communication
5. **Implement proper error handling** for all operations
6. **Test on multiple devices** to ensure compatibility
7. **Handle device orientation changes** properly in your UI

## Troubleshooting

### Common Issues

**Discovery not finding devices:**

- Ensure both devices have WiFi enabled
- Check that required permissions are granted
- Verify devices support WiFi Direct
- Try restarting WiFi Direct on both devices

**Connection failures:**

- Ensure devices are in range (typically 100-200 meters)
- Check for interference from other WiFi networks
- Verify both apps are using the same library version
- Try connecting in reverse order (swap host/client roles)

**Data not being received:**

- Verify connection is fully established (wait for onDataChannelReady)
- Check that data listener is set before sending
- Ensure JSON serialization is working correctly
- Verify data size limits (large data should be chunked)

**Permission denied errors:**

- Use PermissionsHelper to check and request permissions
- Handle different permission requirements across Android versions
- Provide clear rationale to users about why permissions are needed

## Sample Apps

Check out the `app/` directory for complete sample applications demonstrating:

- Basic multiplayer game setup
- File transfer between devices
- Chat application
- Real-time collaborative drawing

## Contributing

Contributions are welcome! Please read our contributing guidelines and submit pull requests.

## License

This library is released under the MIT License. See LICENSE file for details.