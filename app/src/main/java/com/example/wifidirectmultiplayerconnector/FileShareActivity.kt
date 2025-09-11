package com.example.wifidirectmultiplayerconnector

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.format.Formatter.formatFileSize
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.wifidirectmultiplayerconnector.ui.theme.WiFiDirectMultiplayerConnectorTheme
import com.wifidirect.connector.*
import com.wifidirect.connector.data.DeviceInfo
import com.wifidirect.connector.data.MessagePacket
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.collections.reversed

class FileShareActivity : ComponentActivity() {

    private lateinit var wifiConnector: WiFiDirectConnector
    private lateinit var fileTransferManager: FileTransferManager
    private var photoUri: Uri? = null
    private var receivedFiles = mutableStateOf<List<ReceivedFile>>(emptyList())
    private var activeTransfers = mutableStateOf<Map<String, TransferProgress>>(emptyMap())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        wifiConnector = WiFiDirectConnector.getInstance(this)
        fileTransferManager = wifiConnector.getFileTransferManager()

        setContent {
            WiFiDirectMultiplayerConnectorTheme {
                FileShareScreen()
            }
        }

        setupFileTransfer()
    }

    private fun setupFileTransfer() {
        // Initialize the file transfer manager with its listener
        fileTransferManager.initialize(object : FileTransferListener {
            override fun onTransferStarted(transferId: String, fileInfo: FileInfo) {
                runOnUiThread {
                    Toast.makeText(
                        this@FileShareActivity,
                        "Transfer started: ${fileInfo.name}", Toast.LENGTH_SHORT
                    ).show()
                    updateActiveTransfers()
                }
            }

            override fun onTransferProgress(
                transferId: String,
                bytesTransferred: Long,
                totalBytes: Long
            ) {
                runOnUiThread {
                    updateActiveTransfers()
                }
            }

            override fun onTransferCompleted(transferId: String, file: File?) {
                runOnUiThread {
                    file?.let {
                        // Add to received files list
                        val fileType = determineFileType(it.name)
                        val newFile = ReceivedFile(
                            name = it.name,
                            type = fileType,
                            path = it.absolutePath,
                            timestamp = System.currentTimeMillis(),
                            size = it.length()
                        )

                        receivedFiles.value = receivedFiles.value + newFile

                        Toast.makeText(
                            this@FileShareActivity,
                            "File received: ${it.name}", Toast.LENGTH_SHORT
                        ).show()
                    }
                    updateActiveTransfers()
                }
            }

            override fun onTransferFailed(transferId: String, reason: String) {
                runOnUiThread {
                    Toast.makeText(
                        this@FileShareActivity,
                        "Transfer failed: $reason", Toast.LENGTH_SHORT
                    ).show()
                    updateActiveTransfers()
                }
            }

            override fun onFileReceiveRequested(transferId: String, fileInfo: FileInfo) {
                runOnUiThread {
                    // Auto-accept files and save to Downloads
                    val downloadsDir = Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOWNLOADS
                    )
                    fileTransferManager.acceptFileTransfer(transferId, downloadsDir)

                    Toast.makeText(
                        this@FileShareActivity,
                        "Receiving file: ${fileInfo.name}", Toast.LENGTH_SHORT
                    ).show()
                }
            }
        })

        // Set up the main message listener to handle both game messages and file transfers
        wifiConnector.setMessageListener(object : MessageListener {
            override fun onMessageSent(packet: MessagePacket) {
                // File transfer messages handled automatically
            }

            override fun onGameMessageReceived(message: GameMessage) {
                // Handle any game messages if needed
            }

            override fun onRawDataReceived(packet: MessagePacket) {
                // Handle any raw data if needed
            }

            override fun onMessageFailed(reason: String) {
                runOnUiThread {
                    Toast.makeText(
                        this@FileShareActivity,
                        "Message failed: $reason", Toast.LENGTH_SHORT
                    ).show()
                }
            }
        })
    }

    private fun updateActiveTransfers() {
        activeTransfers.value = fileTransferManager.getActiveTransfers()
    }

    private fun determineFileType(fileName: String): String {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "jpg", "jpeg", "png", "gif", "bmp", "webp" -> "image"
            "mp4", "avi", "mov", "wmv", "flv", "mkv", "3gp" -> "video"
            "mp3", "wav", "aac", "flac", "ogg", "m4a" -> "audio"
            "pdf" -> "pdf"
            "txt", "doc", "docx" -> "document"
            "zip", "rar", "7z" -> "archive"
            else -> "file"
        }
    }

    private fun createImageFile(): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val imageFileName = "JPEG_${timeStamp}_"
        val storageDir = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        return File.createTempFile(imageFileName, ".jpg", storageDir)
    }

    @Composable
    fun FileShareScreen() {
        var connectionState by remember { mutableStateOf(ConnectionState.DISCONNECTED) }
        var showPermissionDialog by remember { mutableStateOf(false) }
        var debugInfo by remember { mutableStateOf("") }
        val receivedFilesList by receivedFiles
        val activeTransfersList by activeTransfers

        val context = LocalContext.current

        // Handle intent extras for auto-triggering specific actions
        val intentTab = remember { intent.getStringExtra("tab") }
        val intentAction = remember { intent.getStringExtra("action") }
        val showReceiverOnly = remember { intent.getBooleanExtra("receiver_only", false) }
        val isHostMode = remember { intent.getBooleanExtra("host_mode", false) }
        val isHostDashboard = remember { intent.getBooleanExtra("host_dashboard", false) }
        val filterType = remember { intent.getStringExtra("filter_type") }

        // Filter received files based on type if specified
        val filteredFilesList = remember(receivedFilesList, filterType) {
            if (filterType != null) {
                receivedFilesList.filter { it.type == filterType }
            } else {
                receivedFilesList
            }
        }

        // Permission launchers (only if not receiver-only mode)
        val cameraPermissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { isGranted ->
            if (isGranted) {
                takePhoto()
            } else {
                Toast.makeText(context, "Camera permission denied", Toast.LENGTH_SHORT).show()
            }
        }

        val storagePermissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { permissions ->
            val allGranted = permissions.values.all { it }
            if (allGranted) {
                showPermissionDialog = false
            } else {
                Toast.makeText(
                    context, "Storage permissions needed for file sharing",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        // File picker launchers (only if not receiver-only mode)
        val imagePickerLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.GetContent()
        ) { uri ->
            uri?.let { sendFile(it, "image") }
        }

        val videoPickerLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.GetContent()
        ) { uri ->
            uri?.let { sendFile(it, "video") }
        }

        val filePickerLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.GetContent()
        ) { uri ->
            uri?.let { sendFile(it, "file") }
        }

        val cameraLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.TakePicture()
        ) { success ->
            if (success) {
                photoUri?.let { sendFile(it, "photo") }
            }
        }

        // Auto-trigger actions based on intent extras (only if not receiver-only mode)
        LaunchedEffect(intentTab, intentAction) {
            if (!showReceiverOnly) {
                when {
                    intentAction == "camera" -> {
                        Toast.makeText(context, "Taking photo...", Toast.LENGTH_SHORT).show()
                        // Trigger camera
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                            == PackageManager.PERMISSION_GRANTED
                        ) {
                            takePhoto()
                            photoUri?.let { uri -> cameraLauncher.launch(uri) }
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }

                    intentTab == "photos" -> {
                        Toast.makeText(context, "Select photos to share...", Toast.LENGTH_SHORT)
                            .show()
                        imagePickerLauncher.launch("image/*")
                    }

                    intentTab == "videos" -> {
                        Toast.makeText(context, "Select videos to share...", Toast.LENGTH_SHORT)
                            .show()
                        videoPickerLauncher.launch("video/*")
                    }

                    intentTab == "files" -> {
                        Toast.makeText(context, "Select files to share...", Toast.LENGTH_SHORT)
                            .show()
                        filePickerLauncher.launch("*/*")
                    }
                }
            }
        }

        // Connection state observer
        LaunchedEffect(Unit) {
            wifiConnector.connectionState.collect { state ->
                connectionState = state
                debugInfo = "Connection: ${state.name} at ${System.currentTimeMillis()}"

                // Log connection state changes
                Toast.makeText(
                    context,
                    "Connection state: ${state.name}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        // Check permissions on start (only if not receiver-only mode)
        LaunchedEffect(Unit) {
            if (!showReceiverOnly && !hasStoragePermissions()) {
                showPermissionDialog = true
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            // Header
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
                            text = if (isHostDashboard) {
                                "Host Dashboard - Complete File Manager"
                            } else if (isHostMode) {
                                if (filterType != null) {
                                    "Host Monitor - ${filterType.replaceFirstChar { it.uppercase() }} Files"
                                } else {
                                    "Host Monitor - All Received Files"
                                }
                            } else if (showReceiverOnly) {
                                "Received Files"
                            } else {
                                "WiFi Direct File Share"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(
                                    color = when (connectionState) {
                                        ConnectionState.CONNECTED -> Color.Green
                                        ConnectionState.JOINING, ConnectionState.HOSTING -> Color.Blue
                                        ConnectionState.CREATING_ROOM -> Color.Yellow
                                        else -> Color.Red
                                    },
                                    shape = CircleShape
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when (connectionState) {
                                ConnectionState.CONNECTED -> {
                                    if (isHostMode || isHostDashboard) {
                                        "Connected - Monitoring client content"
                                    } else if (showReceiverOnly) {
                                        "Connected - Receiving files"
                                    } else {
                                        "Connected - Ready to share files"
                                    }
                                }
                                ConnectionState.JOINING -> "Joining room..."
                                ConnectionState.HOSTING -> {
                                    if (isHostMode || isHostDashboard) {
                                        "Hosting room - Ready to receive client content"
                                    } else {
                                        "Hosting room - Waiting for players"
                                    }
                                }
                                ConnectionState.CREATING_ROOM -> "Creating room..."
                                ConnectionState.DISCONNECTED -> {
                                    if (isHostMode || isHostDashboard) {
                                        "Disconnected - No client content being received"
                                    } else if (showReceiverOnly) {
                                        "Disconnected - No files being received"
                                    } else {
                                        "Disconnected - Go back and connect first"
                                    }
                                }
                                else -> connectionState.name
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Instructions card (modified for receiver-only mode)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Info,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isHostMode || isHostDashboard) {
                                "Host Content Monitor"
                            } else if (showReceiverOnly) {
                                "Receiving Files"
                            } else {
                                "How to Share Files"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isHostMode || isHostDashboard) {
                            when (connectionState) {
                                ConnectionState.CONNECTED -> {
                                    if (filterType != null) {
                                        val capitalizedType =
                                            filterType.replaceFirstChar { it.uppercase() }
                                        "✅ Monitoring $capitalizedType files from connected clients. All $capitalizedType files will appear below."
                                    } else {
                                        "✅ Monitoring all content from connected clients. Files, photos, videos, and messages will appear below."
                                    }
                                }

                                ConnectionState.HOSTING -> {
                                    if (filterType != null) {
                                        val capitalizedType =
                                            filterType.replaceFirstChar { it.uppercase() }
                                        "Hosting room. $capitalizedType files from joining clients will appear below."
                                    } else {
                                        "Hosting room. All content from joining clients will appear below."
                                    }
                                }

                                ConnectionState.DISCONNECTED -> "Room not active. Previously received content is shown below."
                                else -> "Preparing to monitor client content..."
                            }
                        } else if (showReceiverOnly) {
                            when (connectionState) {
                                ConnectionState.CONNECTED -> "✅ Connected! Files sent by the other device will appear below."
                                ConnectionState.DISCONNECTED -> "Not connected. Files received during connections will be shown here."
                                else -> "Connection in progress... Ready to receive files."
                            }
                        } else {
                            when (connectionState) {
                                ConnectionState.CONNECTED -> "✅ Connected! You can now share files using the buttons below."
                                ConnectionState.DISCONNECTED -> "1. Go back to main screen\n2. Connect with another device\n3. Return here to share files"
                                else -> "Connection in progress... Please wait."
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Active transfers
            if (activeTransfersList.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "Active Transfers (${activeTransfersList.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        activeTransfersList.values.forEach { transfer ->
                            ActiveTransferItem(transfer = transfer)
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // File sharing options - only show if NOT receiver-only mode OR if it's host dashboard
            if (!showReceiverOnly || isHostDashboard) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isHostDashboard) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isHostDashboard) "Host Tools & File Sharing" else "Share Files",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isHostDashboard) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface
                            )

                            if (connectionState != ConnectionState.CONNECTED && !isHostDashboard) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "(Connect first)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        if (isHostDashboard) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "As host, you can share files with clients and monitor all received content",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                            )
                        }

                        // Test connection button (temporary for debugging)
                        if (connectionState != ConnectionState.CONNECTED) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    Toast.makeText(
                                        context,
                                        "Go back to main screen and connect devices first.\nCurrent state: ${connectionState.name}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary
                                )
                            ) {
                                Icon(Icons.Filled.Info, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Connection Help")
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Action buttons - now always enabled for testing
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            FileActionButton(
                                icon = Icons.Filled.Add,
                                label = "Camera",
                                color = MaterialTheme.colorScheme.primary,
                                enabled = true, // Always enabled for testing
                                onClick = {
                                    if (connectionState != ConnectionState.CONNECTED) {
                                        Toast.makeText(
                                            context,
                                            "Testing mode - Connection not required",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }

                                    if (ContextCompat.checkSelfPermission(
                                            context, Manifest.permission.CAMERA
                                        ) == PackageManager.PERMISSION_GRANTED
                                    ) {
                                        takePhoto()
                                        photoUri?.let { uri -> cameraLauncher.launch(uri) }
                                    } else {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                }
                            )

                            FileActionButton(
                                icon = Icons.Filled.Star,
                                label = "Photos",
                                color = MaterialTheme.colorScheme.secondary,
                                enabled = true, // Always enabled for testing
                                onClick = {
                                    if (connectionState != ConnectionState.CONNECTED) {
                                        Toast.makeText(
                                            context,
                                            "Testing mode - Connection not required",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    imagePickerLauncher.launch("image/*")
                                }
                            )

                            FileActionButton(
                                icon = Icons.Filled.PlayArrow,
                                label = "Videos",
                                color = MaterialTheme.colorScheme.tertiary,
                                enabled = true, // Always enabled for testing
                                onClick = {
                                    if (connectionState != ConnectionState.CONNECTED) {
                                        Toast.makeText(
                                            context,
                                            "Testing mode - Connection not required",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    videoPickerLauncher.launch("video/*")
                                }
                            )

                            FileActionButton(
                                icon = Icons.Filled.Add,
                                label = "Files",
                                color = MaterialTheme.colorScheme.outline,
                                enabled = true, // Always enabled for testing
                                onClick = {
                                    if (connectionState != ConnectionState.CONNECTED) {
                                        Toast.makeText(
                                            context,
                                            "Testing mode - Connection not required",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    filePickerLauncher.launch("*/*")
                                }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Received files section - main focus for receiver-only mode
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                colors = CardDefaults.cardColors(
                    containerColor = if (showReceiverOnly) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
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
                            tint = if (showReceiverOnly) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isHostMode || isHostDashboard) {
                                if (filterType != null) {
                                    "Client ${filterType.replaceFirstChar { it.uppercase() }}s (${filteredFilesList.size})"
                                } else {
                                    "All Client Content (${filteredFilesList.size})"
                                }
                            } else {
                                "Received Files (${filteredFilesList.size})"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (showReceiverOnly) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (filteredFilesList.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (showReceiverOnly) 400.dp else 200.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Filled.Star,
                                    contentDescription = null,
                                    modifier = Modifier.size(if (showReceiverOnly) 64.dp else 48.dp),
                                    tint = (if (showReceiverOnly) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary).copy(
                                        alpha = 0.6f
                                    )
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (isHostMode || isHostDashboard) {
                                        if (connectionState == ConnectionState.CONNECTED || connectionState == ConnectionState.HOSTING) {
                                            if (filterType != null) {
                                                val capitalizedType =
                                                    filterType.replaceFirstChar { it.uppercase() }
                                                "Ready to receive ${capitalizedType}s from clients\n${capitalizedType} files will appear here when shared by connected clients"
                                            } else {
                                                "Ready to receive content from clients\nFiles, photos, and videos will appear here when shared by connected clients"
                                            }
                                        } else {
                                            if (filterType != null) {
                                                val capitalizedType =
                                                    filterType.replaceFirstChar { it.uppercase() }
                                                "No ${capitalizedType}s received from clients yet\nHost a room to start receiving client ${capitalizedType}s"
                                            } else {
                                                "No client content received yet\nHost a room to start receiving client files"
                                            }
                                        }
                                    } else if (showReceiverOnly) {
                                        if (connectionState == ConnectionState.CONNECTED) {
                                            "Ready to receive files\nFiles will appear here when shared by connected device"
                                        } else {
                                            "No files received yet\nConnect to start receiving files"
                                        }
                                    } else {
                                        if (connectionState == ConnectionState.CONNECTED) {
                                            "No files received yet"
                                        } else {
                                            "Connect to start receiving files"
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = (if (showReceiverOnly) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface).copy(
                                        alpha = 0.7f
                                    ),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredFilesList.reversed()) { file ->
                                ReceivedFileItem(file = file, isReceiverMode = showReceiverOnly)
                            }
                        }
                    }
                }
            }

            // Back button
            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = { finish() },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (showReceiverOnly) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                )
            ) {
                Icon(Icons.Filled.ArrowBack, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isHostMode || isHostDashboard) "Back to Host Dashboard" else if (showReceiverOnly) "Back" else "Back to Main")
            }
        }

        // Permission dialog (only if not receiver-only mode)
        if (!showReceiverOnly && showPermissionDialog) {
            AlertDialog(
                onDismissRequest = { showPermissionDialog = false },
                title = { Text("Permissions Required") },
                text = { Text("File sharing requires storage permissions to save and access files.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            requestStoragePermissions(storagePermissionLauncher)
                        }
                    ) {
                        Text("Grant Permissions")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showPermissionDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }

    @Composable
    fun ActiveTransferItem(transfer: TransferProgress) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier.padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (transfer.isOutgoing) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = transfer.fileInfo.name,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${transfer.progress}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { transfer.progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    fun FileActionButton(
        icon: ImageVector,
        label: String,
        color: Color,
        enabled: Boolean = true,
        onClick: () -> Unit
    ) {
        val effectiveColor = if (enabled) color else color.copy(alpha = 0.4f)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clickable(enabled = enabled) { onClick() }
        ) {
            Card(
                modifier = Modifier.size(60.dp),
                colors = CardDefaults.cardColors(
                    containerColor = effectiveColor.copy(alpha = 0.1f)
                )
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = label,
                        modifier = Modifier.size(24.dp),
                        tint = effectiveColor
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = effectiveColor
            )
        }
    }

    @Composable
    fun ReceivedFileItem(file: ReceivedFile, isReceiverMode: Boolean = false) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (isReceiverMode) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // File preview or icon
                when (file.type) {
                    "image" -> {
                        if (file.path.isNotEmpty() && File(file.path).exists()) {
                            // Show a placeholder for image files
                            Card(
                                modifier = Modifier.size(60.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f)
                                )
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(
                                            Icons.Filled.Star,
                                            contentDescription = null,
                                            modifier = Modifier.size(24.dp),
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                        Text(
                                            text = "IMG",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontSize = 8.sp,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            }
                        } else {
                            FileTypeIcon(Icons.Filled.Star, MaterialTheme.colorScheme.secondary)
                        }
                    }

                    "video" -> {
                        FileTypeIcon(Icons.Filled.PlayArrow, MaterialTheme.colorScheme.tertiary)
                    }

                    "audio" -> {
                        FileTypeIcon(Icons.Filled.Star, MaterialTheme.colorScheme.primary)
                    }

                    "pdf" -> {
                        FileTypeIcon(Icons.Filled.Star, Color.Red)
                    }

                    else -> {
                        FileTypeIcon(
                            Icons.Filled.Add,
                            if (isReceiverMode) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.outline
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // File info
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Medium,
                        color = if (isReceiverMode) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = formatTimestamp(file.timestamp),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isReceiverMode) MaterialTheme.colorScheme.onSecondaryContainer.copy(
                            alpha = 0.6f
                        ) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    Text(
                        text = formatFileSize(file.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isReceiverMode) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary
                    )
                    if (file.path.isNotEmpty()) {
                        Text(
                            text = " Saved to Downloads",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isReceiverMode) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.tertiary
                        )
                    }
                }

                // View button
                if (file.path.isNotEmpty()) {
                    IconButton(
                        onClick = { openFile(File(file.path)) }
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = "Open file",
                            tint = if (isReceiverMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun FileTypeIcon(icon: ImageVector, color: Color) {
        Card(
            modifier = Modifier.size(60.dp),
            colors = CardDefaults.cardColors(
                containerColor = color.copy(alpha = 0.1f)
            )
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = color
                )
            }
        }
    }

    private fun takePhoto() {
        photoUri = FileProvider.getUriForFile(
            this,
            "com.example.wifidirectmultiplayerconnector.fileprovider",
            createImageFile()
        )
    }

    private fun sendFile(uri: Uri, fileType: String) {
        lifecycleScope.launch {
            try {
                val fileName = getFileName(uri) ?: "unknown_file"

                // Send the actual file
                fileTransferManager.sendFile(uri, fileName, object : FileTransferListener {
                    override fun onTransferStarted(transferId: String, fileInfo: FileInfo) {
                        Toast.makeText(
                            this@FileShareActivity,
                            "Sending ${fileInfo.name}...", Toast.LENGTH_SHORT
                        ).show()
                    }

                    override fun onTransferProgress(
                        transferId: String,
                        bytesTransferred: Long,
                        totalBytes: Long
                    ) {
                        // Progress handled by activeTransfers observer
                    }

                    override fun onTransferCompleted(transferId: String, file: File?) {
                        Toast.makeText(
                            this@FileShareActivity,
                            "File sent successfully!", Toast.LENGTH_SHORT
                        ).show()
                    }

                    override fun onTransferFailed(transferId: String, reason: String) {
                        Toast.makeText(
                            this@FileShareActivity,
                            "Failed to send file: $reason", Toast.LENGTH_SHORT
                        ).show()
                    }

                    override fun onFileReceiveRequested(transferId: String, fileInfo: FileInfo) {}
                })

            } catch (e: Exception) {
                Toast.makeText(
                    this@FileShareActivity,
                    "Error: ${e.message}", Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun getFileName(uri: Uri): String? {
        return contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            cursor.moveToFirst()
            cursor.getString(nameIndex)
        }
    }

    private fun openFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(
                this,
                "com.example.wifidirectmultiplayerconnector.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, contentResolver.getType(uri))
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot open file: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun hasStoragePermissions(): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) ==
                    PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) ==
                    PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                    PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStoragePermissions(launcher: androidx.activity.result.ActivityResultLauncher<Array<String>>) {
        val permissions =
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                arrayOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_AUDIO
                )
            } else {
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        launcher.launch(permissions)
    }

    private fun formatTimestamp(timestamp: Long): String {
        val sdf = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    private fun formatFileSize(size: Long): String {
        return when {
            size < 1024 -> "$size B"
            size < 1024 * 1024 -> "${size / 1024} KB"
            size < 1024 * 1024 * 1024 -> "${size / (1024 * 1024)} MB"
            else -> "${size / (1024 * 1024 * 1024)} GB"
        }
    }

    data class ReceivedFile(
        val name: String,
        val type: String,
        val path: String,
        val timestamp: Long,
        val size: Long
    )
}