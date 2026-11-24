package com.thakku.assistant.sms

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters

private const val TAG = "SmsAnalysisWorker"

/**
 * Lightweight background worker invoked by [ChronosSmsReceiver] ONLY for SMS messages
 * that passed Stage 1 local regex filtering and SHA-256 deduplication.
 *
 * Offloads Stage 2 Gemini structured extraction and scheduling completely out of
 * `BroadcastReceiver.onReceive()` so Android 16 never kills or ANRs the receiver.
 */
class SmsAnalysisWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sender = inputData.getString(KEY_SENDER)?.takeIf { it.isNotBlank() } ?: return Result.failure()
        val body = inputData.getString(KEY_BODY)?.takeIf { it.isNotBlank() } ?: return Result.failure()
        val receivedEpochMs = inputData.getLong(KEY_RECEIVED_EPOCH_MS, System.currentTimeMillis())

        return try {
            val engine = SmsReminderEngine.getInstance(applicationContext)
            val outcome = engine.processIncomingSms(
                sender = sender,
                body = body,
                receivedEpochMs = receivedEpochMs
            )
            Log.d(TAG, "Stage 2 SMS processing finished for $sender -> ${outcome.javaClass.simpleName}")
            Result.success()
        } catch (t: Throwable) {
            Log.w(TAG, "SmsAnalysisWorker error (attempt=$runAttemptCount): ${t.javaClass.simpleName}: ${t.message}")
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_SENDER = "sms_sender"
        const val KEY_BODY = "sms_body"
        const val KEY_RECEIVED_EPOCH_MS = "sms_received_epoch_ms"
        private const val MAX_RETRIES = 2

        /**
         * Enqueues a deduplicated WorkManager job keyed by the SMS SHA-256 hash.
         * Returns true if WorkManager accepted the request, or false if unavailable (e.g. unit tests).
         */
        fun enqueue(
            context: Context,
            dedupHash: String,
            sender: String,
            body: String,
            receivedEpochMs: Long
        ): Boolean {
            return try {
                val input = Data.Builder()
                    .putString(KEY_SENDER, sender.take(120))
                    .putString(KEY_BODY, body.take(2_000))
                    .putLong(KEY_RECEIVED_EPOCH_MS, receivedEpochMs)
                    .build()

                val request = OneTimeWorkRequestBuilder<SmsAnalysisWorker>()
                    .setInputData(input)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .addTag("chronos_sms_stage2")
                    .build()

                val uniqueName = "chronos_sms_${dedupHash.take(16)}"
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(uniqueName, ExistingWorkPolicy.KEEP, request)
                true
            } catch (t: Throwable) {
                Log.d(TAG, "WorkManager enqueue unavailable in current runtime: ${t.message}")
                false
            }
        }
    }
}
