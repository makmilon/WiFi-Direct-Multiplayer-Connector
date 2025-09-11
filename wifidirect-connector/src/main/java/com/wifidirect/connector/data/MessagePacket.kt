package com.wifidirect.connector.data

import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import java.util.*

/**
 * Represents a message packet for data transmission
 */
data class MessagePacket(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val type: DataType,
    val data: String,
    val checksum: String? = null
) {

    companion object {
        val gson = Gson()

        /**
         * Create a packet from any data object
         */
        fun create(data: Any): MessagePacket {
            val type = when (data) {
                is String -> DataType.TEXT
                is ByteArray -> DataType.BINARY
                else -> DataType.JSON
            }

            val dataString = when (type) {
                DataType.TEXT -> data as String
                DataType.BINARY -> Base64.encodeToString(data as ByteArray, Base64.DEFAULT)
                DataType.JSON -> gson.toJson(data)
            }

            return MessagePacket(
                type = type,
                data = dataString,
                checksum = generateChecksum(dataString)
            )
        }

        /**
         * Create packet from JSON string
         */
        fun fromJson(json: String): MessagePacket {
            return try {
                gson.fromJson(json, MessagePacket::class.java)
            } catch (e: JsonSyntaxException) {
                throw IllegalArgumentException("Invalid packet JSON: ${e.message}")
            }
        }

        fun generateChecksum(data: String): String {
            return data.hashCode().toString()
        }
    }

    /**
     * Convert packet to JSON string for transmission
     */
    fun toJson(): String {
        return gson.toJson(this)
    }

    /**
     * Get the actual data object from the packet
     */
    inline fun <reified T> getData(): T? {
        return try {
            when (type) {
                DataType.TEXT -> {
                    if (T::class == String::class) data as T else null
                }

                DataType.BINARY -> {
                    if (T::class == ByteArray::class) {
                        Base64.decode(data, Base64.DEFAULT) as T
                    } else null
                }

                DataType.JSON -> {
                    gson.fromJson(data, T::class.java)
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Verify packet integrity
     */
    fun isValid(): Boolean {
        return checksum == null || checksum == generateChecksum(data)
    }
}

/**
 * Types of data that can be transmitted
 */
enum class DataType {
    TEXT,
    JSON,
    BINARY
}