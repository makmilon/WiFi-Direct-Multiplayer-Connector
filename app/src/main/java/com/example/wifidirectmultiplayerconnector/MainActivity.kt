package com.example.wifidirectmultiplayerconnector

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.example.wifidirectmultiplayerconnector.ui.theme.WiFiDirectMultiplayerConnectorTheme
import com.wifidirect.connector.*
import com.wifidirect.connector.data.DeviceInfo
import com.wifidirect.connector.data.MessagePacket
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var wifiConnector: WiFiDirectConnector
    private var gameListener: GameListener? = null
    private var messageListener: MessageListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Check and request permissions first
        if (!PermissionsHelper.arePermissionsGranted(this)) {
            PermissionsHelper.requestPermissions(this)
        } else {
            initializeWiFiDirect()
        }

        setContent {
            WiFiDirectMultiplayerConnectorTheme {
                WiFiDirectDemo()
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        PermissionsHelper.handlePermissionResult(
            requestCode, permissions, grantResults,
            object : SimplePermissionListener() {
                override fun onPermissionsGranted() {
                    initializeWiFiDirect()
                }

                override fun onPermissionsDenied(deniedPermissions: List<String>) {
                    // Handle denied permissions
                }
            }
        )
    }

    private fun initializeWiFiDirect() {
        wifiConnector = WiFiDirectConnector.getInstance(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        wifiConnector.cleanup()
    }
}

@Composable
fun WiFiDirectDemo() {
    var currentScreen by remember { mutableStateOf(Screen.MAIN) }
    var connectionState by remember { mutableStateOf(ConnectionState.DISCONNECTED) }
    var discoveredDevices by remember { mutableStateOf<List<DeviceInfo>>(emptyList()) }
    var messages by remember { mutableStateOf<List<String>>(emptyList()) }
    var messageText by remember { mutableStateOf("") }

    val context = LocalContext.current
    val wifiConnector = remember { WiFiDirectConnector.getInstance(context) }

    // Observe connection state
    LaunchedEffect(Unit) {
        wifiConnector.connectionState.collect {
            connectionState = it
        }
    }

    // Observe discovered devices
    LaunchedEffect(Unit) {
        wifiConnector.discoveredDevices.collect {
            discoveredDevices = it
        }
    }

    // Set up message listener
    LaunchedEffect(Unit) {
        wifiConnector.setMessageListener(object : MessageListener {
            override fun onGameMessageReceived(message: GameMessage) {
                when (message.type) {
                    GameMessage.TYPE_CHAT -> {
                        val text = message.data["text"] as? String ?: "Unknown message"
                        messages = messages + "${message.playerId}: $text"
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
                messages = messages + "Message failed: $reason"
            }
        })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Status card
        Card(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = "WiFi Direct Multiplayer Demo",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "Status: ${connectionState.name}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        when (currentScreen) {
            Screen.MAIN -> MainScreen(
                onCreateRoom = {
                    currentScreen = Screen.HOSTING
                    wifiConnector.createRoom(
                        "Demo Game",
                        createGameListener { messages = messages + it })
                },
                onJoinRoom = {
                    currentScreen = Screen.JOINING
                    wifiConnector.discoverRooms(createGameListener { messages = messages + it })
                }
            )

            Screen.HOSTING -> HostingScreen(
                messages = messages,
                onBack = {
                    currentScreen = Screen.MAIN
                    wifiConnector.leaveRoom()
                }
            )

            Screen.JOINING -> JoiningScreen(
                devices = discoveredDevices,
                onSelectDevice = { device ->
                    currentScreen = Screen.CONNECTED
                    wifiConnector.joinRoom(device, createGameListener { messages = messages + it })
                },
                onBack = {
                    currentScreen = Screen.MAIN
                    wifiConnector.stopDiscovery()
                }
            )

            Screen.CONNECTED -> ConnectedScreen(
                messages = messages,
                messageText = messageText,
                onMessageTextChange = { messageText = it },
                onSendMessage = {
                    if (messageText.isNotBlank()) {
                        val chatMessage = GameMessage(
                            type = GameMessage.TYPE_CHAT,
                            playerId = "Player1", // In real app, use actual player ID
                            data = mapOf("text" to messageText)
                        )
                        wifiConnector.sendGameMessage(chatMessage)
                        messageText = ""
                    }
                },
                onBack = {
                    currentScreen = Screen.MAIN
                    wifiConnector.leaveRoom()
                }
            )
        }
    }
}

@Composable
fun MainScreen(
    onCreateRoom: () -> Unit,
    onJoinRoom: () -> Unit
) {
    val context = LocalContext.current

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Choose an option:",
            style = MaterialTheme.typography.headlineSmall
        )

        Button(
            onClick = onCreateRoom,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Create Game Room")
        }

        Button(
            onClick = onJoinRoom,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Join Game Room")
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = {
                val intent = Intent(context, FileShareActivity::class.java)
                context.startActivity(intent)
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary
            )
        ) {
            Text("Share Photos & Files")
        }
    }
}

@Composable
fun HostingScreen(
    messages: List<String>,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Host header card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Room Host Dashboard",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Waiting for players to join your room...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "All content received from clients will appear below",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                )
            }
        }

        // Host content monitoring section
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Received Content Monitor",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Monitor all files, photos, videos, and messages from your room members:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Quick action buttons for host
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // View all received files button
                    Button(
                        onClick = {
                            val intent = Intent(context, FileShareActivity::class.java)
                            intent.putExtra("receiver_only", true)
                            intent.putExtra("host_mode", true)
                            context.startActivity(intent)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.Star, contentDescription = "View Files")
                            Spacer(Modifier.height(4.dp))
                            Text("All Files", fontSize = 11.sp)
                        }
                    }

                    // View photos only
                    Button(
                        onClick = {
                            val intent = Intent(context, FileShareActivity::class.java)
                            intent.putExtra("receiver_only", true)
                            intent.putExtra("host_mode", true)
                            intent.putExtra("filter_type", "image")
                            context.startActivity(intent)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary
                        )
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.Star, contentDescription = "View Photos")
                            Spacer(Modifier.height(4.dp))
                            Text("Photos", fontSize = 11.sp)
                        }
                    }

                    // View videos only
                    Button(
                        onClick = {
                            val intent = Intent(context, FileShareActivity::class.java)
                            intent.putExtra("receiver_only", true)
                            intent.putExtra("host_mode", true)
                            intent.putExtra("filter_type", "video")
                            context.startActivity(intent)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary
                        )
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "View Videos")
                            Spacer(Modifier.height(4.dp))
                            Text("Videos", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Text messages from clients
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier.padding(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Messages from Clients (${messages.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (messages.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(32.dp),
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "No messages yet\nMessages from room members will appear here",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(messages.reversed()) { message ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            ) {
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(8.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Host actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Quick access to full file manager
            Button(
                onClick = {
                    val intent = Intent(context, FileShareActivity::class.java)
                    intent.putExtra("host_dashboard", true)
                    context.startActivity(intent)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Icon(Icons.Filled.Share, contentDescription = "Full Dashboard")
                Spacer(Modifier.width(4.dp))
                Text("Full Dashboard", fontSize = 12.sp)
            }

            // Stop hosting
            Button(
                onClick = onBack,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                )
            ) {
                Icon(Icons.Filled.ExitToApp, contentDescription = "Stop Hosting")
                Spacer(Modifier.width(4.dp))
                Text("Stop Hosting", fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun JoiningScreen(
    devices: List<DeviceInfo>,
    onSelectDevice: (DeviceInfo) -> Unit,
    onBack: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Available Game Rooms",
            style = MaterialTheme.typography.headlineSmall
        )

        if (devices.isEmpty()) {
            Text("Searching for games...")
            CircularProgressIndicator()
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(devices) { device ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSelectDevice(device) }
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = device.name,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Status: ${device.status}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        Button(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Back")
        }
    }
}

@Composable
fun ConnectedScreen(
    messages: List<String>,
    messageText: String,
    onMessageTextChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Connected to Game",
            style = MaterialTheme.typography.headlineSmall
        )

        // File sharing options - moved to top for better visibility
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Share,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Share Files & Media",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Share photos, videos, and files with your connected friend:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val intent = Intent(context, FileShareActivity::class.java)
                            intent.putExtra("tab", "photos")
                            context.startActivity(intent)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.Star, contentDescription = "Share Photo")
                            Spacer(Modifier.height(4.dp))
                            Text("Photos", fontSize = 12.sp)
                        }
                    }

                    Button(
                        onClick = {
                            val intent = Intent(context, FileShareActivity::class.java)
                            intent.putExtra("tab", "videos")
                            context.startActivity(intent)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary
                        )
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Share Video")
                            Spacer(Modifier.height(4.dp))
                            Text("Videos", fontSize = 12.sp)
                        }
                    }

                    Button(
                        onClick = {
                            val intent = Intent(context, FileShareActivity::class.java)
                            intent.putExtra("tab", "files")
                            context.startActivity(intent)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary
                        )
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Share File")
                            Spacer(Modifier.height(4.dp))
                            Text("Files", fontSize = 12.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Quick action button for camera
                Button(
                    onClick = {
                        val intent = Intent(context, FileShareActivity::class.java)
                        intent.putExtra("action", "camera")
                        context.startActivity(intent)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Take Photo")
                    Spacer(Modifier.width(8.dp))
                    Text("Take & Share Photo")
                }

                Spacer(modifier = Modifier.height(8.dp))

                // View received files button
                Button(
                    onClick = {
                        val intent = Intent(context, FileShareActivity::class.java)
                        intent.putExtra("receiver_only", true)
                        context.startActivity(intent)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    )
                ) {
                    Icon(Icons.Filled.Star, contentDescription = "View Received Files")
                    Spacer(Modifier.width(8.dp))
                    Text("View Received Files")
                }
            }
        }

        MessagesList(messages = messages)

        // Text messaging row
        Card(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp)
            ) {
                Text(
                    text = "Send Message",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = messageText,
                        onValueChange = onMessageTextChange,
                        label = { Text("Type message...") },
                        modifier = Modifier.weight(1f)
                    )

                    Button(onClick = onSendMessage) {
                        Icon(Icons.Filled.Send, contentDescription = "Send")
                    }
                }
            }
        }

        Button(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error
            )
        ) {
            Icon(Icons.Filled.ExitToApp, contentDescription = "Disconnect")
            Spacer(Modifier.width(8.dp))
            Text("Disconnect")
        }
    }
}

@Composable
fun MessagesList(messages: List<String>) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(messages) { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

enum class Screen {
    MAIN, HOSTING, JOINING, CONNECTED
}

private fun createGameListener(onMessage: (String) -> Unit): GameListener {
    return object : GameListener {
        override fun onRoomCreated(roomName: String) {
            onMessage("Room created: $roomName")
        }

        override fun onJoinedRoom() {
            onMessage("Joined room successfully")
        }

        override fun onLeftRoom() {
            onMessage("Left room")
        }

        override fun onSearchingForRooms() {
            onMessage("Searching for rooms...")
        }

        override fun onRoomsFound(rooms: List<DeviceInfo>) {
            onMessage("Found ${rooms.size} rooms")
        }

        override fun onPlayerJoined(player: DeviceInfo) {
            onMessage("Player joined: ${player.name}")
        }

        override fun onPlayerLeft(player: DeviceInfo) {
            onMessage("Player left: ${player.name}")
        }

        override fun onError(error: String) {
            onMessage("Error: $error")
        }
    }
}

@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    WiFiDirectMultiplayerConnectorTheme {
        WiFiDirectDemo()
    }
}