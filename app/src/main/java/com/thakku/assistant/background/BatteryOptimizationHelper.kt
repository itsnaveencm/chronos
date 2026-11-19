package com.thakku.assistant.background

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log

private const val TAG = "BatteryOptimizationHelper"

object BatteryOptimizationHelper {

    /**
     * Checks if the app is currently exempt from battery optimizations ("Unrestricted" mode).
     * On Android 16 / Nothing OS, this is critical for background network socket access during Doze.
     */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        } else {
            true
        }
    }

    /**
     * Requests unrestricted background execution via ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS.
     * If the direct prompt fails or is restricted by OEM policies, falls back to the system battery settings.
     */
    fun requestIgnoreBatteryOptimizations(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true

        return try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Log.i(TAG, "Launched ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS for ${context.packageName}")
            true
        } catch (e: Exception) {
            Log.w(TAG, "Direct ignore battery optimizations request failed, falling back to settings list: ${e.message}")
            openBatteryOptimizationSettings(context)
        }
    }

    /**
     * Opens the global battery optimization whitelist screen.
     */
    fun openBatteryOptimizationSettings(context: Context): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Fallback to app details settings: ${e.message}")
            openAppDetailsSettings(context)
        }
    }

    /**
     * Opens the Application Info screen where users on Nothing OS can set Battery to 'Unrestricted'.
     */
    fun openAppDetailsSettings(context: Context): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open app details settings: ${e.message}")
            false
        }
    }
}
