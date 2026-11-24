package com.thakku.assistant.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsMessage
import android.util.Log
import com.thakku.assistant.background.KillSwitchManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "ChronosSmsReceiver"

/**
 * Strictly READ-ONLY SMS BroadcastReceiver (`android.provider.Telephony.SMS_RECEIVED`).
 *
 * Android 16 Efficiency & Safety Guarantees:
 * - Reassembles multi-part SMS PDUs cleanly per originating sender into one complete message string.
 * - Executes Stage 1 zero-API local regex pre-filter and SHA-256 deduplication in <2ms inside `goAsync()`.
 * - Drops OTPs, spam, promos, and duplicates immediately without waking WorkManager or calling Gemini.
 * - Offloads Stage 2 Gemini structured extraction to [SmsAnalysisWorker] (`WorkManager`) so Android 16
 *   never ANRs or kills the receiver during network/LLM latency.
 * - NEVER requests or uses `SEND_SMS` and NEVER replies to SMS messages.
 */
class ChronosSmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (KillSwitchManager.isKillSwitchActive(context)) {
            Log.d(TAG, "Kill switch active; ignoring incoming SMS broadcast.")
            return
        }

        val aggregated = extractMessagesBySender(intent)
        if (aggregated.isEmpty()) return

        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.Default + SupervisorJob()).launch {
            try {
                val engine = SmsReminderEngine.getInstance(appCtx)
                for (sms in aggregated) {
                    val precheck = engine.prefilterIncomingSms(
                        sender = sms.sender,
                        body = sms.body,
                        receivedEpochMs = sms.timestampMs
                    )
                    if (!precheck.shouldRunStage2) {
                        continue
                    }

                    // Offload Stage 2 Gemini extraction to WorkManager keyed by SHA-256 hash
                    val enqueued = SmsAnalysisWorker.enqueue(
                        context = appCtx,
                        dedupHash = precheck.dedupHash,
                        sender = sms.sender,
                        body = sms.body,
                        receivedEpochMs = sms.timestampMs
                    )
                    if (!enqueued) {
                        // Safe bounded fallback when WorkManager is unavailable (e.g. Robolectric JVM tests)
                        withTimeoutOrNull(8_000L) {
                            engine.processIncomingSms(
                                sender = sms.sender,
                                body = sms.body,
                                receivedEpochMs = sms.timestampMs
                            )
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Error handling incoming SMS broadcast: ${t.javaClass.simpleName}: ${t.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    data class ReassembledSms(
        val sender: String,
        val body: String,
        val timestampMs: Long,
        val partCount: Int = 1
    )

    companion object {
        /**
         * Reassembles multi-part SMS PDUs from an `SMS_RECEIVED` broadcast Intent,
         * concatenating all parts belonging to the same originating address in order into
         * a single complete message string before Stage 1 filtering or hashing.
         */
        fun extractMessagesBySender(intent: Intent): List<ReassembledSms> {
            val smsParts = parseSmsParts(intent)
            if (smsParts.isEmpty()) return emptyList()

            val groupedBodies = LinkedHashMap<String, StringBuilder>()
            val groupedDisplaySenders = HashMap<String, String>()
            val groupedTimestamps = HashMap<String, Long>()
            val groupedCounts = HashMap<String, Int>()

            for (part in smsParts) {
                val rawSender = part.displayOriginatingAddress?.trim().takeIf { !it.isNullOrBlank() }
                    ?: part.originatingAddress?.trim().takeIf { !it.isNullOrBlank() }
                    ?: "Unknown"
                val senderKey = rawSender.lowercase()
                val text = part.displayMessageBody ?: part.messageBody ?: ""
                val ts = part.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()

                groupedBodies.getOrPut(senderKey) { StringBuilder() }.append(text)
                groupedDisplaySenders.putIfAbsent(senderKey, rawSender)
                groupedTimestamps.putIfAbsent(senderKey, ts)
                groupedCounts[senderKey] = (groupedCounts[senderKey] ?: 0) + 1
            }

            return groupedBodies.mapNotNull { (key, sb) ->
                val fullBody = sb.toString().trim()
                if (fullBody.isBlank()) {
                    null
                } else {
                    ReassembledSms(
                        sender = groupedDisplaySenders[key] ?: "Unknown",
                        body = fullBody,
                        timestampMs = groupedTimestamps[key] ?: System.currentTimeMillis(),
                        partCount = groupedCounts[key] ?: 1
                    )
                }
            }
        }

        @Suppress("DEPRECATION")
        private fun parseSmsParts(intent: Intent): List<SmsMessage> {
            val fromTelephony = try {
                Telephony.Sms.Intents.getMessagesFromIntent(intent)?.toList().orEmpty()
            } catch (t: Throwable) {
                Log.w(TAG, "Telephony.Sms.Intents.getMessagesFromIntent failed: ${t.message}")
                emptyList()
            }
            if (fromTelephony.isNotEmpty()) return fromTelephony

            // Explicit PDU fallback when raw byte[][] pdus are supplied directly
            val rawPdus = intent.extras?.get("pdus") as? Array<*> ?: return emptyList()
            val format = intent.getStringExtra("format")
            val parsed = ArrayList<SmsMessage>(rawPdus.size)
            for (raw in rawPdus) {
                val bytes = raw as? ByteArray ?: continue
                val msg = runCatching {
                    if (!format.isNullOrBlank()) {
                        SmsMessage.createFromPdu(bytes, format)
                    } else {
                        SmsMessage.createFromPdu(bytes, SmsMessage.FORMAT_3GPP)
                    }
                }.getOrNull()
                if (msg != null) parsed.add(msg)
            }
            return parsed
        }
    }
}
