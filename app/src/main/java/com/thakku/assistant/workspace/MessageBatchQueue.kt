package com.thakku.assistant.workspace

import android.util.Log
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "MessageBatchQueue"

class MessageBatchQueue(
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default),
    private val batchWindowMs: Long = 2500L
) {
    // Contact name -> list of accumulated messages in the current window
    private val pendingBatches = ConcurrentHashMap<String, MutableList<String>>()

    // Contact name -> current active Job waiting for batchWindowMs
    private val activeJobs = ConcurrentHashMap<String, Job>()

    fun enqueue(contactName: String, messageText: String) {
        val cleanContact = contactName.trim().lowercase()
        val list = pendingBatches.getOrPut(cleanContact) { mutableListOf() }
        synchronized(list) {
            list.add(messageText.trim())
        }
    }

    fun getPendingMessages(contactName: String): List<String> {
        val cleanContact = contactName.trim().lowercase()
        val list = pendingBatches[cleanContact] ?: return emptyList()
        synchronized(list) {
            return list.toList()
        }
    }

    fun clearQueue(contactName: String) {
        val cleanContact = contactName.trim().lowercase()
        activeJobs.remove(cleanContact)?.cancel()
        pendingBatches.remove(cleanContact)
    }

    /**
     * Enqueues an incoming message from a contact.
     * When the batch window expires without new messages, [onBatchReady] is invoked with the combined text.
     */
    fun enqueueMessage(
        contactName: String,
        messageText: String,
        onBatchReady: suspend (combinedText: String) -> Unit
    ) {
        val cleanContact = contactName.trim().lowercase()

        val list = pendingBatches.getOrPut(cleanContact) { mutableListOf() }
        synchronized(list) {
            list.add(messageText.trim())
        }

        // Cancel previous timer to extend window for new incoming message
        activeJobs[cleanContact]?.cancel()

        activeJobs[cleanContact] = scope.launch {
            try {
                delay(batchWindowMs)

                val messagesToProcess: List<String>
                synchronized(list) {
                    messagesToProcess = list.toList()
                    list.clear()
                }
                activeJobs.remove(cleanContact)

                if (messagesToProcess.isNotEmpty()) {
                    val combined = if (messagesToProcess.size == 1) {
                        messagesToProcess.first()
                    } else {
                        messagesToProcess.joinToString("\n")
                    }
                    Log.i(TAG, "Batch ready for '$contactName' (${messagesToProcess.size} messages): $combined")
                    onBatchReady(combined)
                }
            } catch (_: CancellationException) {
                Log.d(TAG, "Batch job cancelled for '$contactName'")
            }
        }
    }

    /**
     * Immediately cancels any pending batch and discards accumulated messages for this contact.
     * Used when PM is received or owner takes over.
     */
    fun cancelBatch(contactName: String) {
        val cleanContact = contactName.trim().lowercase()
        activeJobs[cleanContact]?.cancel()
        activeJobs.remove(cleanContact)
        pendingBatches.remove(cleanContact)
        Log.i(TAG, "Cancelled and cleared pending batch for '$contactName'")
    }

    fun hasPendingBatch(contactName: String): Boolean {
        val cleanContact = contactName.trim().lowercase()
        return activeJobs[cleanContact]?.isActive == true
    }
}
