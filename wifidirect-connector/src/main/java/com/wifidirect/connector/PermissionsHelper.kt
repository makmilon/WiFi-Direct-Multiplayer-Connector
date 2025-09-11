package com.wifidirect.connector

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Helper class for managing WiFi Direct permissions across different Android versions.
 * Simplifies the complex permission requirements for WiFi Direct functionality.
 */
object PermissionsHelper {

    const val WIFI_DIRECT_PERMISSIONS_REQUEST_CODE = 1001

    /**
     * Get all required permissions for WiFi Direct functionality
     * based on the device's Android version
     */
    fun getRequiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+
            arrayOf(
                Manifest.permission.ACCESS_WIFI_STATE,
                Manifest.permission.CHANGE_WIFI_STATE,
                Manifest.permission.INTERNET,
                Manifest.permission.NEARBY_WIFI_DEVICES
            )
        } else {
            // Android 6-12
            arrayOf(
                Manifest.permission.ACCESS_WIFI_STATE,
                Manifest.permission.CHANGE_WIFI_STATE,
                Manifest.permission.INTERNET,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        }
    }

    /**
     * Check if all required WiFi Direct permissions are granted
     */
    fun arePermissionsGranted(context: Context): Boolean {
        return getRequiredPermissions().all { permission ->
            ContextCompat.checkSelfPermission(
                context,
                permission
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Get list of missing permissions that need to be requested
     */
    fun getMissingPermissions(context: Context): List<String> {
        return getRequiredPermissions().filter { permission ->
            ContextCompat.checkSelfPermission(
                context,
                permission
            ) != PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Request WiFi Direct permissions from the user
     */
    fun requestPermissions(
        activity: Activity,
        requestCode: Int = WIFI_DIRECT_PERMISSIONS_REQUEST_CODE
    ) {
        val missingPermissions = getMissingPermissions(activity)
        if (missingPermissions.isNotEmpty()) {
            ActivityCompat.requestPermissions(
                activity,
                missingPermissions.toTypedArray(),
                requestCode
            )
        }
    }

    /**
     * Handle the result of permission requests
     */
    fun handlePermissionResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
        listener: PermissionResultListener
    ) {
        if (requestCode == WIFI_DIRECT_PERMISSIONS_REQUEST_CODE) {
            val deniedPermissions = mutableListOf<String>()

            for (i in permissions.indices) {
                if (grantResults[i] != PackageManager.PERMISSION_GRANTED) {
                    deniedPermissions.add(permissions[i])
                }
            }

            if (deniedPermissions.isEmpty()) {
                listener.onPermissionsGranted()
            } else {
                listener.onPermissionsDenied(deniedPermissions)
            }
        }
    }

    /**
     * Check if the device supports WiFi Direct
     */
    fun isWifiDirectSupported(context: Context): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
    }

    /**
     * Get user-friendly explanation for each permission
     */
    fun getPermissionExplanation(permission: String): String {
        return when (permission) {
            Manifest.permission.ACCESS_WIFI_STATE ->
                "Required to check WiFi state and discover other devices"

            Manifest.permission.CHANGE_WIFI_STATE ->
                "Required to enable WiFi Direct and establish connections"

            Manifest.permission.INTERNET ->
                "Required for data communication between devices"

            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION ->
                "Required to discover nearby WiFi Direct devices (Android 6-12)"

            Manifest.permission.NEARBY_WIFI_DEVICES ->
                "Required to discover and connect to nearby WiFi devices (Android 13+)"

            else -> "Required for WiFi Direct functionality"
        }
    }

    /**
     * Show a detailed explanation of why permissions are needed
     */
    fun getPermissionRationale(): String {
        return """
            WiFi Direct permissions are required for:
            
            • Discovering nearby devices for multiplayer gaming
            • Establishing peer-to-peer connections
            • Transferring game data and files
            • Creating offline multiplayer experiences
            
            Your data stays local and is never sent to external servers.
        """.trimIndent()
    }

    /**
     * Check if a specific permission should show rationale
     */
    fun shouldShowRationale(activity: Activity, permission: String): Boolean {
        return ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
    }

    /**
     * Get critical permissions that are absolutely required
     */
    fun getCriticalPermissions(): Array<String> {
        return arrayOf(
            Manifest.permission.ACCESS_WIFI_STATE,
            Manifest.permission.CHANGE_WIFI_STATE
        )
    }

    /**
     * Check if critical permissions are granted (minimum for basic functionality)
     */
    fun areCriticalPermissionsGranted(context: Context): Boolean {
        return getCriticalPermissions().all { permission ->
            ContextCompat.checkSelfPermission(
                context,
                permission
            ) == PackageManager.PERMISSION_GRANTED
        }
    }
}

/**
 * Listener interface for permission request results
 */
interface PermissionResultListener {
    /**
     * Called when all requested permissions are granted
     */
    fun onPermissionsGranted()

    /**
     * Called when one or more permissions are denied
     */
    fun onPermissionsDenied(deniedPermissions: List<String>)
}

/**
 * Simple implementation of PermissionResultListener for common use cases
 */
abstract class SimplePermissionListener : PermissionResultListener {
    override fun onPermissionsDenied(deniedPermissions: List<String>) {
        // Default implementation - can be overridden if needed
    }
}