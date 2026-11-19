package com.thakku.assistant.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.thakku.assistant.background.KillSwitchManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private const val TAG = "ChronosSmsReceiver"

/**
 * Strictly READ-ONLY SMS BroadcastReceiver (`android.provider.Telephony.SMS_RECEIVED`).
 * Reassembles multi-part SMS PDUs cleanly per originating sender and dispatches to
 * [SmsReminderEngine] asynchronously via `goAsync()`.
 *
 * NEVER requests or uses `SEND_SMS` and NEVER replies to SMS messages.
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
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            try {
                val engine = SmsReminderEngine.getInstance(appCtx)
                for (sms in aggregated) {
                    engine.processIncomingSms(
                        sender = sms.sender,
                        body = sms.body,
                        receivedEpochMs = sms.timestampMs
                    )
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Error processing incoming SMS: ${t.javaClass.simpleName}: ${t.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    data class ReassembledSms(
        val sender: String,
        val body: String,
        val timestampMs: Long
    )

    companion object {
        /**
         * Reassembles multi-part SMS PDUs from an `SMS_RECEIVED` broadcast Intent,
         * concatenating parts from the same originating address in order.
         */
        fun extractMessagesBySender(intent: Intent): List<ReassembledSms> {
            val smsParts = try {
                Telephony.Sms.Intents.getMessagesFromIntent(intent)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to parse SMS PDUs: ${t.message}")
                null
            } ?: return emptyList()

            if (smsParts.isEmpty()) return emptyList()

            val groupedBodies = LinkedHashMap<String, StringBuilder>()
            val groupedTimestamps = HashMap<String, Long>()

            for (part in smsParts) {
                val sender = part.displayOriginatingAddress?.trim().takeIf { !it.isNullOrBlank() }
                    ?: part.originatingAddress?.trim().takeIf { !it.isNullOrBlank() }
                    ?: "Unknown"
                val text = part.displayMessageBody ?: part.messageBody ?: ""
                val ts = part.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()

                groupedBodies.getOrPut(sender) { StringBuilder() }.append(text)
                if (!groupedTimestamps.containsKey(sender)) {
                    groupedTimestamps[sender] = ts
                }
            }

            return groupedBodies.mapNotNull { (sender, sb) ->
                val fullBody = sb.toString().trim()
                if (fullBody.isBlank()) null
                else ReassembledSms(
                    sender = sender,
                    body = fullBody,
                    timestampMs = groupedTimestamps[sender] ?: System.currentTimeMillis()
                )
            }
        }
    }
}
