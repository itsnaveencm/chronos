package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.background.BatteryOptimizationHelper
import com.thakku.assistant.workspace.MessageDeduplicator
import com.thakku.assistant.workspace.WhatsAppNotificationListenerService
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackgroundMonitoringAuditTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun test01_MessageDeduplicator_DebouncesDuplicatesWithinWindow() {
        val deduplicator = MessageDeduplicator(context)
        val sender = "Mom"
        val message = "Where are you coming home?"

        // First occurrence: must NOT be duplicate
        val isFirstDuplicate = deduplicator.isDuplicateAndRecord(sender, message, windowMs = 6000L)
        assertFalse("First notification should not be debounced", isFirstDuplicate)

        // Rapid duplicate (within 6000ms): MUST be debounced
        val isSecondDuplicate = deduplicator.isDuplicateAndRecord(sender, message, windowMs = 6000L)
        assertTrue("Duplicate notification within 6s must be debounced", isSecondDuplicate)

        // Different message: must NOT be debounced
        val isDifferentDuplicate = deduplicator.isDuplicateAndRecord(sender, "Are you there?", windowMs = 6000L)
        assertFalse("Different message from same contact must not be debounced", isDifferentDuplicate)

        // Same message but different sender: must NOT be debounced
        val isOtherSenderDuplicate = deduplicator.isDuplicateAndRecord("Aarav", message, windowMs = 6000L)
        assertFalse("Same message from different contact must not be debounced", isOtherSenderDuplicate)
    }

    @Test
    fun test02_BatteryOptimizationHelper_ChecksSafely() {
        // Must execute cleanly on Android 16 (SDK 36) without throwing SecurityException or NPE
        val isExempt = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
        assertNotNull(isExempt)
    }

    @Test
    fun test03_BackgroundDiagnosticTracker_ZeroLeakAuditLogs() {
        val tracker = BackgroundDiagnosticTracker.getInstance(context)

        // Record a notification
        tracker.recordNotificationReceived("com.whatsapp")
        var state = tracker.state.value
        assertEquals("com.whatsapp", tracker.state.value.recentEvents.first().summary.substringAfter("from "))
        assertTrue("Notification count must increment", state.totalReceivedNotifications > 0)
        assertTrue("Last notification timestamp must be recorded", state.lastReceivedNotificationTimestamp > 0L)

        // Record message processed
        tracker.recordMessageProcessed("Mom", replied = true)
        state = tracker.state.value
        assertEquals("Mom", state.lastProcessedContact)
        assertTrue("Reply count must increment", state.totalProcessedReplies > 0)
        assertTrue("Last processed timestamp must be recorded", state.lastSuccessfullyProcessedTimestamp > 0L)

        // Ensure zero message body or tokens are present in any log event
        for (event in state.recentEvents) {
            assertFalse("Event summary must never contain confidential chat text", event.summary.contains("Where are you"))
            assertFalse("Event summary must never contain token keys", event.summary.contains("AIza"))
        }

        // Record sanitized error
        tracker.recordProcessingError("Network socket timed out during Doze")
        state = tracker.state.value
        assertEquals("Network socket timed out during Doze", state.lastProcessingError)
    }

    @Test
    fun test04_WhatsAppNotificationListener_RebindSafety() {
        // Calling requestListenerRebind should execute safely
        try {
            WhatsAppNotificationListenerService.requestListenerRebind(context)
        } catch (e: Exception) {
            fail("requestListenerRebind threw unexpected exception: ${e.message}")
        }
    }
}
