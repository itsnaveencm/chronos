package com.thakku.assistant.workspace

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "OwnerAvailabilityManager"
private const val PREFS_NAME = "thakku_owner_availability_prefs"
private const val KEY_OWNER_MODE = "pref_owner_mode"

enum class OwnerMode {
    AUTO,
    AVAILABLE,
    AWAY
}

class OwnerAvailabilityManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _mode = MutableStateFlow(loadPersistedMode())
    val mode: StateFlow<OwnerMode> = _mode.asStateFlow()

    // Per-contact manual takeover timestamps: contact name -> timestamp of owner's manual message
    private val manualTakeoverMap = ConcurrentHashMap<String, Long>()

    // Global last owner activity timestamp
    @Volatile
    private var lastOwnerActivityTime: Long = 0L

    companion object {
        @Volatile
        private var instance: OwnerAvailabilityManager? = null

        fun getInstance(context: Context): OwnerAvailabilityManager {
            return instance ?: synchronized(this) {
                instance ?: OwnerAvailabilityManager(context).also { instance = it }
            }
        }
    }

    private fun loadPersistedMode(): OwnerMode {
        val saved = prefs.getString(KEY_OWNER_MODE, OwnerMode.AUTO.name) ?: OwnerMode.AUTO.name
        return try {
            OwnerMode.valueOf(saved)
        } catch (_: Exception) {
            OwnerMode.AUTO
        }
    }

    fun setMode(newMode: OwnerMode) {
        _mode.value = newMode
        prefs.edit().putString(KEY_OWNER_MODE, newMode.name).apply()
        Log.i(TAG, "Owner mode switched to: $newMode")
    }

    fun recordOwnerActivity() {
        lastOwnerActivityTime = System.currentTimeMillis()
        AutoResponderManager.recordOwnerActivity()
    }

    fun recordManualTakeover(contactName: String) {
        val clean = contactName.trim().lowercase()
        manualTakeoverMap[clean] = System.currentTimeMillis()
        recordOwnerActivity()
        Log.i(TAG, "Owner took over manual control of conversation with '$contactName'. Bot paused for this chat.")
    }

    fun isConversationTakenOverByOwner(contactName: String): Boolean {
        val clean = contactName.trim().lowercase()
        val takeoverTime = manualTakeoverMap[clean] ?: return false
        // Remains paused until explicitly resumed or 4 hours elapsed without contact
        return (System.currentTimeMillis() - takeoverTime) < 4 * 60 * 60 * 1000L
    }

    fun resumeConversationByOwner(contactName: String) {
        val clean = contactName.trim().lowercase()
        manualTakeoverMap.remove(clean)
        Log.i(TAG, "Manual takeover cleared for '$contactName'. Thakku bot resumed.")
    }

    fun clearAllTakeovers() {
        manualTakeoverMap.clear()
        Log.i(TAG, "All conversation takeovers cleared.")
    }

    /**
     * Determines whether the owner is considered AVAILABLE (and therefore the bot should NOT reply).
     * Returns true if bot should stay SILENT, false if bot is free to reply (owner is AWAY).
     */
    fun isOwnerAvailable(contactName: String = ""): Boolean {
        // 1. If this specific conversation was manually taken over by owner, bot MUST stay silent!
        if (contactName.isNotBlank() && isConversationTakenOverByOwner(contactName)) {
            Log.d(TAG, "Owner is in manual takeover mode for $contactName.")
            return true
        }

        return when (_mode.value) {
            OwnerMode.AVAILABLE -> {
                // Explicit AVAILABLE mode: owner is active, bot never auto-replies
                true
            }
            OwnerMode.AWAY -> {
                // Explicit AWAY mode: owner is away, bot may reply
                false
            }
            OwnerMode.AUTO -> {
                // Automatic mode: check if owner had activity within the last 2 minutes
                val isRecent = (System.currentTimeMillis() - lastOwnerActivityTime) < 2 * 60 * 1000L
                if (isRecent) {
                    Log.d(TAG, "AUTO mode: Owner active recently (${System.currentTimeMillis() - lastOwnerActivityTime}ms ago).")
                }
                isRecent
            }
        }
    }
}
