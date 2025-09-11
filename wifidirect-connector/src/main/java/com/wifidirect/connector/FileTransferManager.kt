package com.wifidirect.connector

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.wifidirect.connector.data.MessagePacket
import com.wifidirect.connector.listeners.DataListener
import kotlinx.coroutines.*
import java.io.*
import java.util.*
import kotlin.math.min

/**
 * Handles file transfer operations over WiFi Direct connections.
 * Supports progress tracking, resume functionality, and large file transfers.
 */
class FileTransferManager(
    private val context: Context,
    private val wifiDirectManager: WiFiDirectManager
) {

    private val transferScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val activeTransfers = mutableMapOf<String, TransferSession>()
    private var fileTransferListener: FileTransferListener? = null

    companion object {
        private const val CHUNK_SIZE = 64 * 1024 // 64KB chunks
        private const val FILE_TRANSFER_TYPE = "file_transfer"
        private const val FILE_CHUNK_TYPE = "file_chunk"
        private const val FILE_COMPLETE_TYPE = "file_complete"
        private const val FILE_REQUEST_TYPE = "file_request"
        private const val FILE_ACCEPT_TYPE = "file_accept"
        private const val FILE_REJECT_TYPE = "file_reject"
    }

    /**
     * Send a file to connected peer
     */
    fun sendFile(
        file: File,
        listener: FileTransferListener
    ): String {
        val transferId = UUID.randomUUID().toString()

        if (!file.exists() || !file.canRead()) {
            listener.onTransferFailed(transferId, "File not found or not readable")
            return transferId
        }

        val fileInfo = FileInfo(
            name = file.name,
            size = file.length(),
            mimeType = getMimeType(file.name)
        )

        val transferSession = TransferSession(
            id = transferId,
            fileInfo = fileInfo,
            totalBytes = file.length(),
            isOutgoing = true
        )

        // Set the source file for the transfer
        transferSession.sourceFile = file

        activeTransfers[transferId] = transferSession

        // Send file request first
        val request = FileTransferRequest(
            transferId = transferId,
            fileInfo = fileInfo,
            type = FILE_REQUEST_TYPE
        )

        wifiDirectManager.sendData(request)
        listener.onTransferStarted(transferId, fileInfo)

        return transferId
    }

    /**
     * Send file from URI (content resolver)
     */
    fun sendFile(
        uri: Uri,
        fileName: String,
        listener: FileTransferListener
    ): String {
        val transferId = UUID.randomUUID().toString()

        transferScope.launch {
            try {
                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    val tempFile = File(context.cacheDir, "temp_$transferId")
                    tempFile.outputStream().use { outputStream ->
                        inputStream.copyTo(outputStream)
                    }

                    // Get file size
                    val fileSize = tempFile.length()

                    val fileInfo = FileInfo(
                        name = fileName,
                        size = fileSize,
                        mimeType = getMimeType(fileName)
                    )

                    val transferSession = TransferSession(
                        id = transferId,
                        fileInfo = fileInfo,
                        totalBytes = fileSize,
                        isOutgoing = true
                    )

                    // Set the source file for the transfer
                    transferSession.sourceFile = tempFile

                    activeTransfers[transferId] = transferSession

                    withContext(Dispatchers.Main) {
                        listener.onTransferStarted(transferId, fileInfo)

                        // Send file request first
                        val request = FileTransferRequest(
                            transferId = transferId,
                            fileInfo = fileInfo,
                            type = FILE_REQUEST_TYPE
                        )

                        wifiDirectManager.sendData(request)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    listener.onTransferFailed(transferId, "Failed to read file: ${e.message}")
                }
            }
        }

        return transferId
    }

    /**
     * Accept an incoming file transfer
     */
    fun acceptFileTransfer(transferId: String, destinationDir: File) {
        val session = activeTransfers[transferId] ?: return

        val response = FileTransferResponse(
            transferId = transferId,
            accepted = true,
            type = FILE_ACCEPT_TYPE
        )

        session.destinationFile = File(destinationDir, session.fileInfo.name)
        wifiDirectManager.sendData(response)
    }

    /**
     * Reject an incoming file transfer
     */
    fun rejectFileTransfer(transferId: String, reason: String = "Rejected by user") {
        val response = FileTransferResponse(
            transferId = transferId,
            accepted = false,
            reason = reason,
            type = FILE_REJECT_TYPE
        )

        wifiDirectManager.sendData(response)
        activeTransfers.remove(transferId)
    }

    /**
     * Cancel an ongoing transfer
     */
    fun cancelTransfer(transferId: String) {
        val session = activeTransfers.remove(transferId)
        session?.job?.cancel()

        // Clean up temporary files if they exist
        if (session?.sourceFile?.name?.startsWith("temp_") == true) {
            session.sourceFile?.delete()
        }

        // Notify peer about cancellation
        wifiDirectManager.sendData(FileTransferCancel(transferId))
    }

    /**
     * Set up data listener to handle file transfer messages
     */
    fun initialize(listener: FileTransferListener) {
        // Store the listener but don't set data listener - that will be handled by WiFiDirectConnector
        this.fileTransferListener = listener
    }

    /**
     * Handle file transfer messages routed from WiFiDirectConnector
     */
    fun handleFileTransferMessage(packet: MessagePacket): Boolean {
        val data = packet.getData<Map<String, Any>>() ?: return false
        val type = data["type"] as? String ?: return false

        return if (isFileTransferMessage(type)) {
            fileTransferListener?.let { listener ->
                handleIncomingData(packet, listener)
            }
            true
        } else {
            false
        }
    }

    /**
     * Check if a message type is a file transfer message
     */
    fun isFileTransferMessage(type: String): Boolean {
        return type in listOf(
            FILE_TRANSFER_TYPE,
            FILE_CHUNK_TYPE,
            FILE_COMPLETE_TYPE,
            FILE_REQUEST_TYPE,
            FILE_ACCEPT_TYPE,
            FILE_REJECT_TYPE,
            "file_cancel"
        )
    }

    /**
     * Get progress for all active transfers
     */
    fun getActiveTransfers(): Map<String, TransferProgress> {
        return activeTransfers.mapValues { (_, session) ->
            TransferProgress(
                transferId = session.id,
                fileInfo = session.fileInfo,
                bytesTransferred = session.bytesTransferred,
                totalBytes = session.totalBytes,
                progress = if (session.totalBytes > 0) {
                    (session.bytesTransferred.toFloat() / session.totalBytes * 100).toInt()
                } else 0,
                isOutgoing = session.isOutgoing
            )
        }
    }

    /**
     * Clean up resources
     */
    fun cleanup() {
        activeTransfers.values.forEach { session ->
            session.job?.cancel()
            // Clean up temporary files if they exist
            if (session.sourceFile?.name?.startsWith("temp_") == true) {
                session.sourceFile?.delete()
            }
        }
        activeTransfers.clear()
        transferScope.cancel()
    }

    // Private methods

    private fun handleIncomingData(packet: MessagePacket, listener: FileTransferListener) {
        val data = packet.getData<Map<String, Any>>() ?: return
        val type = data["type"] as? String ?: return

        when (type) {
            FILE_REQUEST_TYPE -> handleFileRequest(data, listener)
            FILE_ACCEPT_TYPE -> handleFileAccepted(data, listener)
            FILE_REJECT_TYPE -> handleFileRejected(data, listener)
            FILE_CHUNK_TYPE -> handleFileChunk(data, listener)
            FILE_COMPLETE_TYPE -> handleFileComplete(data, listener)
        }
    }

    private fun handleFileRequest(data: Map<String, Any>, listener: FileTransferListener) {
        val transferId = data["transferId"] as? String ?: return
        val fileInfoMap = data["fileInfo"] as? Map<String, Any> ?: return

        val fileInfo = FileInfo(
            name = fileInfoMap["name"] as? String ?: "unknown",
            size = (fileInfoMap["size"] as? Number)?.toLong() ?: 0L,
            mimeType = fileInfoMap["mimeType"] as? String
        )

        val session = TransferSession(
            id = transferId,
            fileInfo = fileInfo,
            totalBytes = fileInfo.size,
            isOutgoing = false
        )

        activeTransfers[transferId] = session
        listener.onFileReceiveRequested(transferId, fileInfo)
    }

    private fun handleFileAccepted(data: Map<String, Any>, listener: FileTransferListener) {
        val transferId = data["transferId"] as? String ?: return
        val session = activeTransfers[transferId] ?: return

        // Start sending file chunks
        startFileTransfer(session, listener)
    }

    private fun handleFileRejected(data: Map<String, Any>, listener: FileTransferListener) {
        val transferId = data["transferId"] as? String ?: return
        val reason = data["reason"] as? String ?: "Transfer rejected"

        activeTransfers.remove(transferId)
        listener.onTransferFailed(transferId, reason)
    }

    private fun handleFileChunk(data: Map<String, Any>, listener: FileTransferListener) {
        val transferId = data["transferId"] as? String ?: return
        val chunkIndex = (data["chunkIndex"] as? Number)?.toInt() ?: return
        val chunkData = data["data"] as? String ?: return
        val isLast = data["isLast"] as? Boolean ?: false

        val session = activeTransfers[transferId] ?: return

        transferScope.launch {
            try {
                val bytes = Base64.decode(chunkData, Base64.DEFAULT)

                session.destinationFile?.let { file ->
                    file.parentFile?.mkdirs()

                    RandomAccessFile(file, "rw").use { raf ->
                        raf.seek(chunkIndex * CHUNK_SIZE.toLong())
                        raf.write(bytes)
                    }

                    session.bytesTransferred += bytes.size

                    withContext(Dispatchers.Main) {
                        listener.onTransferProgress(
                            transferId,
                            session.bytesTransferred,
                            session.totalBytes
                        )
                    }

                    if (isLast) {
                        withContext(Dispatchers.Main) {
                            activeTransfers.remove(transferId)
                            listener.onTransferCompleted(transferId, file)
                        }

                        // Send completion confirmation
                        wifiDirectManager.sendData(
                            FileTransferComplete(transferId, FILE_COMPLETE_TYPE)
                        )
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    listener.onTransferFailed(transferId, "File write error: ${e.message}")
                }
                activeTransfers.remove(transferId)
            }
        }
    }

    private fun handleFileComplete(data: Map<String, Any>, listener: FileTransferListener) {
        val transferId = data["transferId"] as? String ?: return
        val session = activeTransfers.remove(transferId)

        session?.let {
            // Clean up temporary files if they exist
            if (it.sourceFile?.name?.startsWith("temp_") == true) {
                it.sourceFile?.delete()
            }
            listener.onTransferCompleted(transferId, it.destinationFile)
        }
    }

    private fun startFileTransfer(session: TransferSession, listener: FileTransferListener) {
        session.job = transferScope.launch {
            try {
                val file = session.sourceFile ?: return@launch
                val fileInputStream = FileInputStream(file)
                val buffer = ByteArray(CHUNK_SIZE)
                var chunkIndex = 0
                var bytesRead: Int

                while (fileInputStream.read(buffer).also { bytesRead = it } != -1) {
                    val chunkData = if (bytesRead == CHUNK_SIZE) {
                        buffer
                    } else {
                        buffer.copyOf(bytesRead)
                    }

                    val encodedData = Base64.encodeToString(chunkData, Base64.DEFAULT)
                    val isLast = session.bytesTransferred + bytesRead >= session.totalBytes

                    val chunk = FileChunk(
                        transferId = session.id,
                        chunkIndex = chunkIndex,
                        data = encodedData,
                        isLast = isLast,
                        type = FILE_CHUNK_TYPE
                    )

                    wifiDirectManager.sendData(chunk)

                    session.bytesTransferred += bytesRead

                    withContext(Dispatchers.Main) {
                        listener.onTransferProgress(
                            session.id,
                            session.bytesTransferred,
                            session.totalBytes
                        )
                    }

                    chunkIndex++
                    delay(10) // Small delay to prevent overwhelming the connection
                }

                fileInputStream.close()

            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    listener.onTransferFailed(session.id, "Transfer error: ${e.message}")
                }
                activeTransfers.remove(session.id)
            }
        }
    }

    private fun getMimeType(fileName: String): String? {
        return when (fileName.substringAfterLast('.').lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            "mp4" -> "video/mp4"
            "mp3" -> "audio/mpeg"
            else -> null
        }
    }
}

/**
 * Information about a file being transferred
 */
data class FileInfo(
    val name: String,
    val size: Long,
    val mimeType: String? = null
)

/**
 * Progress information for file transfers
 */
data class TransferProgress(
    val transferId: String,
    val fileInfo: FileInfo,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val progress: Int,
    val isOutgoing: Boolean
)

/**
 * Internal class to track transfer sessions
 */
private data class TransferSession(
    val id: String,
    val fileInfo: FileInfo,
    val totalBytes: Long,
    val isOutgoing: Boolean,
    var bytesTransferred: Long = 0L,
    var sourceFile: File? = null,
    var destinationFile: File? = null,
    var job: Job? = null
)

/**
 * Listener for file transfer events
 */
interface FileTransferListener {
    fun onTransferStarted(transferId: String, fileInfo: FileInfo)
    fun onTransferProgress(transferId: String, bytesTransferred: Long, totalBytes: Long)
    fun onTransferCompleted(transferId: String, file: File?)
    fun onTransferFailed(transferId: String, reason: String)
    fun onFileReceiveRequested(transferId: String, fileInfo: FileInfo)
}

// Data classes for file transfer protocol
private data class FileTransferRequest(
    val transferId: String,
    val fileInfo: FileInfo,
    val type: String
)

private data class FileTransferResponse(
    val transferId: String,
    val accepted: Boolean,
    val reason: String? = null,
    val type: String
)

private data class FileChunk(
    val transferId: String,
    val chunkIndex: Int,
    val data: String,
    val isLast: Boolean,
    val type: String
)

private data class FileTransferComplete(
    val transferId: String,
    val type: String
)

private data class FileTransferCancel(
    val transferId: String,
    val type: String = "file_cancel"
)