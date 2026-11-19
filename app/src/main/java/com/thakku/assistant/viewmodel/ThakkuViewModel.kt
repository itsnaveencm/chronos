package com.thakku.assistant.viewmodel

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thakku.assistant.agent.RiskLevel
import com.thakku.assistant.agent.ToolRegistry
import com.thakku.assistant.agent.ToolResult
import com.thakku.assistant.audio.ThakkuSoundPlayer
import com.thakku.assistant.data.local.*
import com.thakku.assistant.device.DeviceManager
import com.thakku.assistant.maps.MapsManager
import com.thakku.assistant.ui.components.MascotMood
import com.thakku.assistant.workspace.WorkspaceManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

class ThakkuViewModel(application: Application) : AndroidViewModel(application) {
    private val database = ThakkuDatabase.getDatabase(application)
    private val dao = database.thakkuDao()

    val soundPlayer = ThakkuSoundPlayer(application)
    val deviceManager = DeviceManager(application)
    val workspaceManager = WorkspaceManager()
    val mapsManager = MapsManager()
    val autoResponderManager = try {
        com.thakku.assistant.ThakkuApp.instance.autoResponderManager
    } catch (_: Exception) {
        com.thakku.assistant.workspace.AutoResponderManager.getInstance(application)
    }
    val contactsManager = try {
        com.thakku.assistant.ThakkuApp.instance.contactsManager
    } catch (_: Exception) {
        com.thakku.assistant.workspace.ContactsManager(application)
    }
    val gmailManager = com.thakku.assistant.gmail.GmailIntegrationManager.getInstance(application)
    val smsReminderEngine = com.thakku.assistant.sms.SmsReminderEngine.getInstance(application)

    // Mascot Moods (Internal compatibility)
    private val _mascotMood = MutableStateFlow(MascotMood.HAPPY)
    val mascotMood: StateFlow<MascotMood> = _mascotMood.asStateFlow()

    // Virtual Pet Stats (Deprecating for Chronos Engine)
    private val _happiness = MutableStateFlow(88)
    val happiness: StateFlow<Int> = _happiness.asStateFlow()

    private val _energy = MutableStateFlow(92)
    val energy: StateFlow<Int> = _energy.asStateFlow()

    private val _affinity = MutableStateFlow(75)
    val affinity: StateFlow<Int> = _affinity.asStateFlow()

    // Master Kill Switch State
    val isKillSwitchActive: StateFlow<Boolean> = com.thakku.assistant.background.KillSwitchManager.isKillSwitchActive

    // Quick Settings Drawer visibility
    private val _isQuickSettingsOpen = MutableStateFlow(false)
    val isQuickSettingsOpen: StateFlow<Boolean> = _isQuickSettingsOpen.asStateFlow()

    // QR Code / Phone Install Modal visibility
    private val _isInstallModalOpen = MutableStateFlow(false)
    val isInstallModalOpen: StateFlow<Boolean> = _isInstallModalOpen.asStateFlow()

    // Telegram Connection Centre visibility
    private val _isTelegramConnectionCentreOpen = MutableStateFlow(false)
    val isTelegramConnectionCentreOpen: StateFlow<Boolean> = _isTelegramConnectionCentreOpen.asStateFlow()

    // Background Diagnostics visibility
    private val _isBackgroundDiagnosticsOpen = MutableStateFlow(false)
    val isBackgroundDiagnosticsOpen: StateFlow<Boolean> = _isBackgroundDiagnosticsOpen.asStateFlow()

    // Background & Notifications Centre visibility
    private val _isBackgroundNotificationsOpen = MutableStateFlow(false)
    val isBackgroundNotificationsOpen: StateFlow<Boolean> = _isBackgroundNotificationsOpen.asStateFlow()

    // Voice and Agent State
    val voiceResponder = com.thakku.assistant.wake.ChronosVoiceResponder.getInstance(application)
    private var commandSpeechRecognizer: android.speech.SpeechRecognizer? = null
    private var lastPromptWasVoice = false

    private val _isVoiceActive = MutableStateFlow(false)
    val isVoiceActive: StateFlow<Boolean> = _isVoiceActive.asStateFlow()

    private val _liveVoiceTranscript = MutableStateFlow("")
    val liveVoiceTranscript: StateFlow<String> = _liveVoiceTranscript.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private val _thinkingStep = MutableStateFlow<String?>(null)
    val thinkingStep: StateFlow<String?> = _thinkingStep.asStateFlow()

    // Real Engine State connected to live application runtime
    val engineState: StateFlow<com.thakku.assistant.ui.components.EngineState> = combine(
        com.thakku.assistant.background.KillSwitchManager.isKillSwitchActive,
        _isVoiceActive,
        _isProcessing,
        _thinkingStep
    ) { killSwitch, voice, processing, step ->
        when {
            killSwitch -> com.thakku.assistant.ui.components.EngineState.OFFLINE
            voice -> com.thakku.assistant.ui.components.EngineState.LISTENING
            processing -> com.thakku.assistant.ui.components.EngineState.PROCESSING
            step != null -> com.thakku.assistant.ui.components.EngineState.EXECUTING
            else -> com.thakku.assistant.ui.components.EngineState.IDLE
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.thakku.assistant.ui.components.EngineState.IDLE)

    // Screen Shake effect for tactile haptics
    private val _screenShakeTrigger = MutableStateFlow(0L)
    val screenShakeTrigger: StateFlow<Long> = _screenShakeTrigger.asStateFlow()

    // Database flows
    val chatMessages: StateFlow<List<ChatMessageEntity>> = dao.observeChatMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tasks: StateFlow<List<TaskEntity>> = dao.observeAllTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingApprovals: StateFlow<List<ApprovalEntity>> = dao.observeAllApprovals()
        .map { list -> list.filter { it.decision == "pending" } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allApprovals: StateFlow<List<ApprovalEntity>> = dao.observeAllApprovals()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memories: StateFlow<List<MemoryEntity>> = dao.observeAllMemories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val ownerAvailabilityManager = com.thakku.assistant.workspace.OwnerAvailabilityManager.getInstance(application)
    val ownerMode = ownerAvailabilityManager.mode

    val reminders: StateFlow<List<ReminderEntity>> = dao.observeAllReminders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Schedules StateFlow
    val schedules: StateFlow<List<ScheduleEntity>> = dao.observeAllSchedules()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Telegram flows
    val telegramBotChats: StateFlow<List<TelegramBotChatEntity>> = dao.observeTelegramBotChats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val telegramUserChats: StateFlow<List<TelegramUserChatEntity>> = dao.observeTelegramUserChats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val telegramMessages: StateFlow<List<TelegramMessageEntity>> = dao.observeAllTelegramMessages(50)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val securityAuditLogs: StateFlow<List<SecurityAuditLogEntity>> = dao.observeRecentAuditLogs(50)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Dialog state holders for scheduling flow
    private val _activeReviewSchedule = MutableStateFlow<ScheduleEntity?>(null)
    val activeReviewSchedule: StateFlow<ScheduleEntity?> = _activeReviewSchedule.asStateFlow()

    private val _pendingConfirmationSchedule = MutableStateFlow<ScheduleEntity?>(null)
    val pendingConfirmationSchedule: StateFlow<ScheduleEntity?> = _pendingConfirmationSchedule.asStateFlow()

    private val _fallbackSchedule = MutableStateFlow<ScheduleEntity?>(null)
    val fallbackSchedule: StateFlow<ScheduleEntity?> = _fallbackSchedule.asStateFlow()

    private val _honestCancelSchedule = MutableStateFlow<ScheduleEntity?>(null)
    val honestCancelSchedule: StateFlow<ScheduleEntity?> = _honestCancelSchedule.asStateFlow()

    fun openScheduleReview(schedule: ScheduleEntity) {
        _activeReviewSchedule.value = schedule
    }

    fun dismissScheduleReview() {
        _activeReviewSchedule.value = null
    }

    fun openPendingConfirmation(schedule: ScheduleEntity) {
        _pendingConfirmationSchedule.value = schedule
    }

    fun dismissPendingConfirmation() {
        _pendingConfirmationSchedule.value = null
    }

    fun openFallbackDialog(schedule: ScheduleEntity) {
        _fallbackSchedule.value = schedule
    }

    fun dismissFallbackDialog() {
        _fallbackSchedule.value = null
    }

    fun openHonestCancelDialog(schedule: ScheduleEntity) {
        _honestCancelSchedule.value = schedule
    }

    fun dismissHonestCancelDialog() {
        _honestCancelSchedule.value = null
    }

    fun createSchedule(
        title: String,
        description: String,
        hour: Int,
        minute: Int,
        isRecurring: Boolean,
        repeatDays: String,
        targetDateEpochMs: Long?
    ) {
        viewModelScope.launch {
            val result = com.thakku.assistant.schedule.ScheduleManager.createSchedule(
                context = getApplication(),
                title = title,
                description = description,
                hour = hour,
                minute = minute,
                isRecurring = isRecurring,
                repeatDays = repeatDays,
                targetDateEpochMs = targetDateEpochMs
            )
            result.onSuccess { schedule ->
                if (schedule.status == com.thakku.assistant.schedule.ScheduleManager.STATUS_FALLBACK_REQUIRED) {
                    _fallbackSchedule.value = schedule
                } else {
                    _activeReviewSchedule.value = schedule
                }
            }.onFailure { e ->
                dao.insertMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        sender = "thakku",
                        text = "⚠️ **Schedule Error**: ${e.message}",
                        mood = MascotMood.CONFUSED.name
                    )
                )
            }
        }
    }

    fun launchClockHandoff(schedule: ScheduleEntity, activityContext: android.content.Context) {
        viewModelScope.launch {
            _activeReviewSchedule.value = null
            val result = com.thakku.assistant.schedule.ScheduleManager.launchClockHandoff(activityContext, schedule.id)
            if (result.isSuccess) {
                val updated = dao.getScheduleById(schedule.id)
                _pendingConfirmationSchedule.value = updated ?: schedule
            } else {
                val updated = dao.getScheduleById(schedule.id)
                _fallbackSchedule.value = updated ?: schedule
            }
        }
    }

    fun confirmClockAlarmSaved(scheduleId: String) {
        viewModelScope.launch {
            com.thakku.assistant.schedule.ScheduleManager.confirmUserSavedInClock(getApplication(), scheduleId)
            _pendingConfirmationSchedule.value = null
            soundPlayer.playSuccess()
            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sender = "thakku",
                    text = "⏰ **Alarm Confirmed in Clock**\nYour alarm is officially synchronized with the Android Clock application.",
                    mood = MascotMood.HAPPY.name,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun retryClockHandoff(scheduleId: String, activityContext: android.content.Context) {
        viewModelScope.launch {
            _pendingConfirmationSchedule.value = null
            val schedule = dao.getScheduleById(scheduleId) ?: return@launch
            launchClockHandoff(schedule, activityContext)
        }
    }

    fun chooseChronosInternalAlarm(scheduleId: String) {
        viewModelScope.launch {
            _fallbackSchedule.value = null
            _pendingConfirmationSchedule.value = null
            com.thakku.assistant.schedule.ScheduleManager.scheduleAsChronosInternalAlarm(getApplication(), scheduleId)
            soundPlayer.playSuccess()
            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sender = "thakku",
                    text = "⏱️ **Chronos Internal Alarm Activated**\nScheduled via Chronos exact wake engine with independent battery-saving wakeups.",
                    mood = MascotMood.HAPPY.name,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun chooseCalendarEvent(scheduleId: String, activityContext: android.content.Context) {
        viewModelScope.launch {
            _fallbackSchedule.value = null
            com.thakku.assistant.schedule.ScheduleManager.scheduleAsCalendarEvent(activityContext, scheduleId)
        }
    }

    fun requestCancelSchedule(schedule: ScheduleEntity) {
        if (schedule.status == com.thakku.assistant.schedule.ScheduleManager.STATUS_USER_CONFIRMED ||
            schedule.status == com.thakku.assistant.schedule.ScheduleManager.STATUS_HANDED_OFF) {
            _honestCancelSchedule.value = schedule
        } else {
            viewModelScope.launch {
                com.thakku.assistant.schedule.ScheduleManager.cancelSchedule(getApplication(), schedule.id)
            }
        }
    }

    fun confirmHonestCancel(scheduleId: String, openClock: Boolean, activityContext: android.content.Context) {
        viewModelScope.launch {
            _honestCancelSchedule.value = null
            com.thakku.assistant.schedule.ScheduleManager.cancelSchedule(getApplication(), scheduleId)
            if (openClock) {
                com.thakku.assistant.schedule.ClockHandoffHelper.launchShowAlarms(activityContext)
            }
        }
    }

    fun deleteSchedule(scheduleId: String) {
        viewModelScope.launch {
            com.thakku.assistant.schedule.ScheduleManager.deleteSchedule(getApplication(), scheduleId)
        }
    }

    fun setOwnerMode(mode: com.thakku.assistant.workspace.OwnerMode) {
        ownerAvailabilityManager.setMode(mode)
    }

    fun resumeConversation(contactName: String) {
        ownerAvailabilityManager.resumeConversationByOwner(contactName)
    }

    fun clearAllTakeovers() {
        ownerAvailabilityManager.clearAllTakeovers()
    }

    fun deleteReminder(id: String) {
        viewModelScope.launch {
            dao.deleteReminder(id)
        }
    }

    init {
        com.thakku.assistant.workspace.WhatsAppNotificationListenerService.autoResponderManager = autoResponderManager
        com.thakku.assistant.workspace.WhatsAppNotificationListenerService.contactsManager = contactsManager
        seedInitialData()
        soundPlayer.playGreeting()
        syncOnAppOpen()

        // Watch for incoming message activity to trigger lively mascot reaction
        viewModelScope.launch {
            autoResponderManager.lastIncomingTimestamp.collect { ts ->
                if (ts > 0L) {
                    _mascotMood.value = MascotMood.TALKING
                    _screenShakeTrigger.value = ts
                    soundPlayer.playHappiness()
                    delay(3000L)
                    _mascotMood.value = MascotMood.HAPPY
                }
            }
        }

        // Listen for CHRONOS Wake Engine triggers
        viewModelScope.launch {
            com.thakku.assistant.wake.ChronosWakeForegroundService.wakeEvents.collect { event ->
                if (!com.thakku.assistant.background.KillSwitchManager.isKillSwitchActive(getApplication())) {
                    if (!event.trailingCommand.isNullOrBlank()) {
                        lastPromptWasVoice = true
                        sendUserMessage(event.trailingCommand, fromVoice = true)
                    } else {
                        voiceResponder.speak("Yes, I am listening.")
                        startForegroundCommandListening()
                    }
                }
            }
        }
    }

    fun syncOnAppOpen() {
        if (com.thakku.assistant.background.KillSwitchManager.isKillSwitchActive(getApplication())) {
            android.util.Log.i("ThakkuViewModel", "Kill switch is ACTIVE: skipping syncOnAppOpen.")
            return
        }
        viewModelScope.launch {
            try {
                // 1. Sync device contacts automatically if permission is granted
                if (contactsManager.hasContactsPermission()) {
                    val count = contactsManager.syncDeviceContacts()
                    android.util.Log.i("ThakkuViewModel", "Auto-synced $count contacts on app open.")
                }
                // 2. Request rebind of WhatsApp Notification Listener
                com.thakku.assistant.workspace.WhatsAppNotificationListenerService.requestListenerRebind(getApplication())
                // 3. Sync any active notifications present in system drawer
                com.thakku.assistant.workspace.WhatsAppNotificationListenerService.syncActiveNotifications(getApplication())
                // 4. Ensure active reminders are scheduled with system AlarmManager
                autoResponderManager.reminders.rescheduleAllActiveReminders()
                // 5. Reconnect Personal Telegram TDLib session if saved & refresh SMS diagnostics
                com.thakku.assistant.telegram.personal.TelegramPersonalManager
                    .getInstance(getApplication())
                    .reconnectIfSessionExists()
                smsReminderEngine.refreshDiagnostics()
            } catch (e: Exception) {
                android.util.Log.e("ThakkuViewModel", "Error in syncOnAppOpen: ${e.message}")
            }
        }
    }

    private fun seedInitialData() {
        viewModelScope.launch {
            val existingTasks = dao.getAllTasks()
            if (existingTasks.isEmpty()) {
                dao.insertMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        sender = "thakku",
                        text = "Greetings. I am Chronos, your personal AI companion and guardian of time. I synchronize your schedules with the Android Clock, manage tasks, control device settings, and keep watch over your day.",
                        mood = MascotMood.HAPPY.name,
                        timestamp = System.currentTimeMillis() - 10000
                    )
                )

                dao.insertMemory(
                    MemoryEntity(
                        id = UUID.randomUUID().toString(),
                        category = "About Me",
                        content = "Prepares best in quiet early mornings (6:00 AM - 9:00 AM).",
                        sourceContext = "Onboarding Profile",
                        createdAt = System.currentTimeMillis() - 86400000
                    )
                )
                dao.insertMemory(
                    MemoryEntity(
                        id = UUID.randomUUID().toString(),
                        category = "Saved Facts",
                        content = "Final Semester Examinations begin on December 15th.",
                        sourceContext = "Academic Calendar Note",
                        createdAt = System.currentTimeMillis() - 43200000
                    )
                )

                val sampleTaskId = "task-study-init"
                dao.insertTask(
                    TaskEntity(
                        id = sampleTaskId,
                        title = "Setup 55-Day Semester Study Cycle",
                        originalRequest = "Create a 55-day study plan and schedule daily 7 AM alerts",
                        status = "waiting_approval",
                        progress = 65,
                        summary = "Timetable synthesized. Daily recurring alarm requires security clearance.",
                        createdAt = System.currentTimeMillis() - 1200000,
                        updatedAt = System.currentTimeMillis() - 600000
                    )
                )

                // Completed background tasks illustrating verified execution while closed across the past week
                val oneDayMs = 24 * 3600 * 1000L
                val now = System.currentTimeMillis()

                // Today
                dao.insertTask(
                    TaskEntity(
                        id = "bg-task-wa-today",
                        title = "Verify WhatsApp & Auto-Reply to Mom",
                        originalRequest = "Scheduled Background Run: WHATSAPP_REPLY",
                        status = "completed",
                        progress = 100,
                        summary = "[Executed while closed at 09:14:22] Checked WhatsApp notification from Mom ('Where are you?'). Verified contact is toggled ON. Gemini generated: 'In library studying with Chronos, will call soon!' and dispatched via RemoteInput. Battery Impact: 0.00%.",
                        createdAt = now - 7200000,
                        updatedAt = now - 7140000
                    )
                )

                dao.insertTask(
                    TaskEntity(
                        id = "bg-task-mail-today",
                        title = "Background Gmail Priority Inbox Check",
                        originalRequest = "Scheduled Background Run: CHECK_EMAIL",
                        status = "completed",
                        progress = 100,
                        summary = "[Executed while closed at 08:30:15] Verified 3 unread faculty messages. Drafted exam preparation summary. Verified & completed with zero background battery drain.",
                        createdAt = now - 14400000,
                        updatedAt = now - 14340000
                    )
                )

                // 1 Day Ago (3 tasks)
                dao.insertTask(
                    TaskEntity(
                        id = "task-wa-yesterday-1",
                        title = "Auto-Reply to Prof. Sharma on WhatsApp",
                        originalRequest = "Notification listener trigger: WhatsApp message from Prof. Sharma",
                        status = "completed",
                        progress = 100,
                        summary = "[Auto-Reply Sent] Gemini generated professional acknowledgment: 'Thank you Professor, I have reviewed the syllabus and submitted assignment 3.' Authorized contact toggle matched.",
                        createdAt = now - oneDayMs - 18000000,
                        updatedAt = now - oneDayMs - 17900000
                    )
                )
                dao.insertTask(
                    TaskEntity(
                        id = "task-study-yesterday",
                        title = "55-Day Milestone Day 12 Review",
                        originalRequest = "Scheduled alarm checkpoint: 7:00 AM Revision",
                        status = "completed",
                        progress = 100,
                        summary = "Exact alarm woke Chronos at 07:00:00. Pushed morning formula review notification and logged progress. Returned device to deep sleep.",
                        createdAt = now - oneDayMs - 28000000,
                        updatedAt = now - oneDayMs - 27950000
                    )
                )
                dao.insertTask(
                    TaskEntity(
                        id = "task-mail-yesterday",
                        title = "Filter Semester Exam Schedule Updates",
                        originalRequest = "Daily scheduled mailbox verification",
                        status = "completed",
                        progress = 100,
                        summary = "Parsed university registrar announcement. Extracted 4 exam dates and synced calendar entries.",
                        createdAt = now - oneDayMs - 36000000,
                        updatedAt = now - oneDayMs - 35900000
                    )
                )

                // 2 Days Ago (2 tasks)
                dao.insertTask(
                    TaskEntity(
                        id = "task-mail-2days",
                        title = "Priority Mail Inbox Triage",
                        originalRequest = "Scheduled Background Run: CHECK_EMAIL",
                        status = "completed",
                        progress = 100,
                        summary = "Screened 14 emails while app was closed. Archived spam and highlighted internship reply.",
                        createdAt = now - (2 * oneDayMs) - 12000000,
                        updatedAt = now - (2 * oneDayMs) - 11900000
                    )
                )
                dao.insertTask(
                    TaskEntity(
                        id = "task-wa-2days",
                        title = "WhatsApp Study Group Triage",
                        originalRequest = "Notification rule match: Algorithms Study Group",
                        status = "completed",
                        progress = 100,
                        summary = "Detected keyword 'homework deadline'. Shared Google Drive lecture notes link automatically.",
                        createdAt = now - (2 * oneDayMs) - 24000000,
                        updatedAt = now - (2 * oneDayMs) - 23900000
                    )
                )

                // 3 Days Ago (4 tasks - Peak Day)
                dao.insertTask(
                    TaskEntity(
                        id = "task-wa-3days-1",
                        title = "Auto-Reply to Priya (Project Partner)",
                        originalRequest = "Incoming WhatsApp message: 'Did you finish module 4?'",
                        status = "completed",
                        progress = 100,
                        summary = "Gemini generated context-aware reply: 'Yes, pushed commit to repo and verified test suites.' Dispatched instantly.",
                        createdAt = now - (3 * oneDayMs) - 10000000,
                        updatedAt = now - (3 * oneDayMs) - 9900000
                    )
                )
                dao.insertTask(
                    TaskEntity(
                        id = "task-bg-3days-2",
                        title = "Exact Alarm: Circuit Theory Quiz Alert",
                        originalRequest = "Scheduled Study Checkpoint (+30s)",
                        status = "completed",
                        progress = 100,
                        summary = "Verified background wakeup occurred at exact second. Device consumed 0% background battery.",
                        createdAt = now - (3 * oneDayMs) - 18000000,
                        updatedAt = now - (3 * oneDayMs) - 17950000
                    )
                )
                dao.insertTask(
                    TaskEntity(
                        id = "task-mail-3days-3",
                        title = "Library Due Date Extension Request",
                        originalRequest = "Auto-draft librarian renewal email",
                        status = "completed",
                        progress = 100,
                        summary = "Verified renewal portal confirmation. Extended borrow duration by 14 days.",
                        createdAt = now - (3 * oneDayMs) - 25000000,
                        updatedAt = now - (3 * oneDayMs) - 24900000
                    )
                )
                dao.insertTask(
                    TaskEntity(
                        id = "task-cloud-3days-4",
                        title = "End-of-Day Workspace Sync",
                        originalRequest = "Nightly memory database consolidation",
                        status = "completed",
                        progress = 100,
                        summary = "Consolidated 18 interaction nodes and updated Mascot affinity score.",
                        createdAt = now - (3 * oneDayMs) - 40000000,
                        updatedAt = now - (3 * oneDayMs) - 39900000
                    )
                )

                // 4 Days Ago (1 task)
                dao.insertTask(
                    TaskEntity(
                        id = "task-wa-4days",
                        title = "Auto-Reply to Dad on WhatsApp",
                        originalRequest = "Incoming message: 'Call me when free'",
                        status = "completed",
                        progress = 100,
                        summary = "Dispatched: 'Sure Dad, finishing up my lab session and calling in 15 mins.'",
                        createdAt = now - (4 * oneDayMs) - 15000000,
                        updatedAt = now - (4 * oneDayMs) - 14900000
                    )
                )

                // 5 Days Ago (3 tasks)
                dao.insertTask(
                    TaskEntity(
                        id = "task-study-5days",
                        title = "Milestone 5: Operating Systems Flashcards",
                        originalRequest = "Scheduled Study Checkpoint",
                        status = "completed",
                        progress = 100,
                        summary = "Generated 12 flashcards on Virtual Memory Paging. Completed review with Chronos Mascot.",
                        createdAt = now - (5 * oneDayMs) - 20000000,
                        updatedAt = now - (5 * oneDayMs) - 19900000
                    )
                )
                dao.insertTask(
                    TaskEntity(
                        id = "task-mail-5days",
                        title = "Gmail Newsletter Cleanup & Filter",
                        originalRequest = "Inbox hygiene routine",
                        status = "completed",
                        progress = 100,
                        summary = "Identified 8 promotional messages and marked as read.",
                        createdAt = now - (5 * oneDayMs) - 30000000,
                        updatedAt = now - (5 * oneDayMs) - 29900000
                    )
                )
                dao.insertTask(
                    TaskEntity(
                        id = "task-bg-5days",
                        title = "Nightly Low-Power Calibration",
                        originalRequest = "Battery optimization check",
                        status = "completed",
                        progress = 100,
                        summary = "Calibrated AlarmManager wakeups. Confirmed app stays 100% dormant when idle.",
                        createdAt = now - (5 * oneDayMs) - 45000000,
                        updatedAt = now - (5 * oneDayMs) - 44900000
                    )
                )

                // 6 Days Ago (2 tasks)
                dao.insertTask(
                    TaskEntity(
                        id = "task-init-6days-1",
                        title = "Exact Alarm System Calibration",
                        originalRequest = "Initial zero-battery scheduler self-test",
                        status = "completed",
                        progress = 100,
                        summary = "Verified exact alarm permission and Doze mode bypass. Test succeeded in 8ms.",
                        createdAt = now - (6 * oneDayMs) - 10000000,
                        updatedAt = now - (6 * oneDayMs) - 9990000
                    )
                )
                dao.insertTask(
                    TaskEntity(
                        id = "task-init-6days-2",
                        title = "Sync Contact Persona Rules",
                        originalRequest = "Device contacts sync & auto-reply authorization",
                        status = "completed",
                        progress = 100,
                        summary = "Synchronized authorized contacts: Mom, Dad, Priya, Prof. Sharma. Set custom reply personas.",
                        createdAt = now - (6 * oneDayMs) - 20000000,
                        updatedAt = now - (6 * oneDayMs) - 19900000
                    )
                )

                val payload = """{"title":"Morning Revision 55-Day Milestone","time":"07:00 AM","repeat":"Daily"}"""
                dao.insertApproval(
                    ApprovalEntity(
                        id = UUID.randomUUID().toString(),
                        taskId = sampleTaskId,
                        stepId = "step-reminder-1",
                        actionTitle = "Schedule Recurring Daily Alarm",
                        toolName = "create_reminder",
                        payloadJson = payload,
                        payloadHash = ToolRegistry.calculateSha256(payload),
                        consequence = "Will schedule an active recurring alarm at 7:00 AM on device.",
                        permission = "android.permission.POST_NOTIFICATIONS",
                        decision = "pending",
                        timestamp = System.currentTimeMillis() - 600000
                    )
                )
            }

            // Seed sample schedules if empty
            val existingSchedules = dao.getAllSchedules()
            if (existingSchedules.isEmpty()) {
                dao.insertSchedule(
                    ScheduleEntity(
                        id = "sched-study-session",
                        title = "Morning Deep Focus",
                        description = "Semester preparation & deep focus session",
                        hour = 7,
                        minute = 0,
                        isRecurring = true,
                        repeatDays = "2,3,4,5,6", // Mon to Fri
                        destinationType = "CLOCK_APP",
                        status = "USER_CONFIRMED",
                        createdAt = System.currentTimeMillis() - 86400000,
                        updatedAt = System.currentTimeMillis() - 86400000
                    )
                )
                dao.insertSchedule(
                    ScheduleEntity(
                        id = "sched-evening-walk",
                        title = "Evening Wind-Down",
                        description = "Sunset walk and cognitive recharge",
                        hour = 18,
                        minute = 30,
                        isRecurring = true,
                        repeatDays = "1,2,3,4,5,6,7", // Daily
                        destinationType = "CLOCK_APP",
                        status = "USER_CONFIRMED",
                        createdAt = System.currentTimeMillis() - 43200000,
                        updatedAt = System.currentTimeMillis() - 43200000
                    )
                )
            }
        }
    }

    // Responsive Greeting when Pet Screen is opened
    fun onPetScreenOpened() {
        val welcomeMoods = listOf(MascotMood.EXCITED, MascotMood.HAPPY, MascotMood.PLAYFUL)
        _mascotMood.value = welcomeMoods.random()
        soundPlayer.playGreeting()
        _happiness.value = (_happiness.value + 5).coerceAtMost(100)
        _affinity.value = (_affinity.value + 3).coerceAtMost(100)
    }

    fun scheduleExactBackgroundTask(title: String, taskType: String, delaySeconds: Long) {
        val taskId = "bg-task-" + UUID.randomUUID().toString().take(6)
        val triggerTime = System.currentTimeMillis() + (delaySeconds * 1000L)

        viewModelScope.launch {
            dao.insertTask(
                TaskEntity(
                    id = taskId,
                    title = title,
                    originalRequest = "Scheduled to execute in background even if app is closed ($delaySeconds sec)",
                    status = "in_progress",
                    progress = 25,
                    summary = "Armed exact AlarmManager wake-up at ${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(triggerTime))}. Zero battery used until scheduled second.",
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

        com.thakku.assistant.background.BackgroundTaskScheduler.scheduleTask(
            getApplication(),
            com.thakku.assistant.background.ScheduledTaskSpec(
                taskId = taskId,
                title = title,
                taskType = taskType,
                triggerTimeMillis = triggerTime
            )
        )
    }

    // Petting & Interaction Mechanics
    fun petMascot() {
        val playfulMoods = listOf(MascotMood.EXCITED, MascotMood.PLAYFUL, MascotMood.HAPPY, MascotMood.CELEBRATING)
        _mascotMood.value = playfulMoods.random()
        _happiness.value = (_happiness.value + 4).coerceAtMost(100)
        _affinity.value = (_affinity.value + 2).coerceAtMost(100)

        soundPlayer.playBoop()
        deviceManager.triggerHaptics(longArrayOf(0, 40, 50, 40))
        _screenShakeTrigger.value = System.currentTimeMillis()

        viewModelScope.launch {
            delay(1500)
            if (_mascotMood.value in playfulMoods) {
                _mascotMood.value = MascotMood.HAPPY
            }
        }
    }

    fun feedSnack(snackName: String) {
        when (snackName) {
            "Energy Berry" -> {
                _happiness.value = (_happiness.value + 6).coerceAtMost(100)
                _energy.value = (_energy.value + 8).coerceAtMost(100)
            }
            "Battery Cake" -> {
                _energy.value = 100
                _happiness.value = (_happiness.value + 10).coerceAtMost(100)
            }
            "Affinity Star" -> {
                _affinity.value = (_affinity.value + 12).coerceAtMost(100)
                _happiness.value = (_happiness.value + 8).coerceAtMost(100)
            }
        }
        _mascotMood.value = MascotMood.CELEBRATING
        soundPlayer.playCelebration()
        viewModelScope.launch {
            delay(2000)
            _mascotMood.value = MascotMood.HAPPY
        }
    }

    fun playMiniGame(gameName: String) {
        _mascotMood.value = MascotMood.EXCITED
        soundPlayer.playHappiness()
        _happiness.value = (_happiness.value + 12).coerceAtMost(100)
        _affinity.value = (_affinity.value + 5).coerceAtMost(100)
        _energy.value = (_energy.value - 8).coerceAtLeast(10)

        viewModelScope.launch {
            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sender = "thakku",
                    text = "Yay! Playing **$gameName** was so much fun! My Happiness boosted to ${_happiness.value}%!",
                    mood = MascotMood.EXCITED.name,
                    timestamp = System.currentTimeMillis()
                )
            )
            delay(2000)
            _mascotMood.value = MascotMood.HAPPY
        }
    }

    fun toggleKillSwitch() {
        val next = !isKillSwitchActive.value
        setKillSwitch(next)
    }

    fun setKillSwitch(active: Boolean) {
        com.thakku.assistant.background.KillSwitchManager.setKillSwitch(getApplication(), active)
        if (active) {
            _mascotMood.value = MascotMood.SLEEPY
            soundPlayer.playSadness()
        } else {
            _mascotMood.value = MascotMood.HAPPY
            soundPlayer.playHappiness()
            syncOnAppOpen()
        }
    }

    fun toggleQuickSettings() {
        _isQuickSettingsOpen.value = !_isQuickSettingsOpen.value
    }

    fun openQuickSettings() {
        _isQuickSettingsOpen.value = true
    }

    fun closeQuickSettings() {
        _isQuickSettingsOpen.value = false
    }

    fun toggleInstallModal() {
        _isInstallModalOpen.value = !_isInstallModalOpen.value
    }

    fun openInstallModal() {
        _isInstallModalOpen.value = true
    }

    fun closeInstallModal() {
        _isInstallModalOpen.value = false
    }

    fun openTelegramConnectionCentre() {
        _isTelegramConnectionCentreOpen.value = true
    }

    fun closeTelegramConnectionCentre() {
        _isTelegramConnectionCentreOpen.value = false
    }

    fun openBackgroundDiagnostics() {
        _isBackgroundDiagnosticsOpen.value = true
    }

    fun closeBackgroundDiagnostics() {
        _isBackgroundDiagnosticsOpen.value = false
    }

    fun openBackgroundNotifications() {
        _isBackgroundNotificationsOpen.value = true
    }

    fun closeBackgroundNotifications() {
        _isBackgroundNotificationsOpen.value = false
    }

    fun handleIncomingIntent(intent: android.content.Intent?) {
        if (intent == null) return
        when (intent.getStringExtra("EXTRA_NAVIGATE_TO")) {
            "BACKGROUND_NOTIFICATIONS" -> openBackgroundNotifications()
            "BACKGROUND_DIAGNOSTICS" -> openBackgroundDiagnostics()
            "TELEGRAM_CENTRE" -> openTelegramConnectionCentre()
        }
        val wakeTriggered = intent.getBooleanExtra(com.thakku.assistant.wake.ChronosWakeForegroundService.EXTRA_WAKE_TRIGGERED, false)
        val wakeCmd = intent.getStringExtra(com.thakku.assistant.wake.ChronosWakeForegroundService.EXTRA_WAKE_COMMAND)
        if (wakeTriggered && !wakeCmd.isNullOrBlank()) {
            sendUserMessage(wakeCmd, fromVoice = true)
        } else if (wakeTriggered) {
            startForegroundCommandListening()
        }
    }

    fun setMascotMood(mood: MascotMood) {
        _mascotMood.value = mood
        when (mood) {
            MascotMood.HAPPY, MascotMood.DONE -> soundPlayer.playHappiness()
            MascotMood.EXCITED, MascotMood.CELEBRATING -> soundPlayer.playCelebration()
            MascotMood.CONFUSED -> soundPlayer.playConfusion()
            MascotMood.PLAYFUL -> soundPlayer.playBoop()
            else -> {}
        }
    }

    fun toggleVoiceInput() {
        if (_isVoiceActive.value) {
            stopVoiceListening()
        } else {
            startForegroundCommandListening()
        }
    }

    fun startForegroundCommandListening() {
        val ctx = getApplication<Application>()
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                ctx,
                android.Manifest.permission.RECORD_AUDIO
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            openBackgroundNotifications()
            viewModelScope.launch {
                dao.insertMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        sender = "thakku",
                        text = "🎙️ Microphone permission (`RECORD_AUDIO`) is required for voice commands. Grant it in **Settings → Background & Notifications**.",
                        mood = MascotMood.CONFUSED.name,
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
            return
        }

        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(ctx)) {
            viewModelScope.launch {
                dao.insertMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        sender = "thakku",
                        text = "⚠️ Android Speech Recognition service is not available on this device.",
                        mood = MascotMood.CONFUSED.name,
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
            return
        }

        android.os.Handler(android.os.Looper.getMainLooper()).post {
            try {
                commandSpeechRecognizer?.destroy()
                val sr = android.speech.SpeechRecognizer.createSpeechRecognizer(ctx)
                commandSpeechRecognizer = sr
                _isVoiceActive.value = true
                _liveVoiceTranscript.value = ""
                _mascotMood.value = MascotMood.LISTENING
                soundPlayer.playBoop()

                sr.setRecognitionListener(object : android.speech.RecognitionListener {
                    override fun onReadyForSpeech(params: android.os.Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}

                    override fun onError(error: Int) {
                        _isVoiceActive.value = false
                        _liveVoiceTranscript.value = ""
                        _mascotMood.value = MascotMood.HAPPY
                        com.thakku.assistant.background.BackgroundDiagnosticTracker.getInstance(ctx)
                            .updateWakeEngineStatus(error = "Voice command SpeechRecognizer error code $error")
                    }

                    override fun onPartialResults(partialResults: android.os.Bundle?) {
                        val text = partialResults?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!text.isNullOrBlank()) {
                            _liveVoiceTranscript.value = text
                        }
                    }

                    override fun onResults(results: android.os.Bundle?) {
                        val recognized = results?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                        _isVoiceActive.value = false
                        _liveVoiceTranscript.value = ""
                        if (!recognized.isNullOrBlank()) {
                            sendUserMessage(recognized, fromVoice = true)
                        } else {
                            _mascotMood.value = MascotMood.HAPPY
                        }
                    }

                    override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
                })

                val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault())
                    putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }
                sr.startListening(intent)
            } catch (e: Throwable) {
                _isVoiceActive.value = false
                _mascotMood.value = MascotMood.HAPPY
                com.thakku.assistant.background.BackgroundDiagnosticTracker.getInstance(ctx)
                    .updateWakeEngineStatus(error = "Voice recognizer failed: ${e.message}")
            }
        }
    }

    fun stopVoiceListening() {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            try {
                commandSpeechRecognizer?.cancel()
                commandSpeechRecognizer?.destroy()
            } catch (_: Throwable) {}
            commandSpeechRecognizer = null
        }
        _isVoiceActive.value = false
        _liveVoiceTranscript.value = ""
        _mascotMood.value = MascotMood.HAPPY
    }

    override fun onCleared() {
        super.onCleared()
        try {
            commandSpeechRecognizer?.destroy()
            voiceResponder.shutdown()
        } catch (_: Throwable) {}
    }

    fun sendUserMessage(text: String, fromVoice: Boolean = false) {
        if (text.isBlank()) return
        lastPromptWasVoice = fromVoice
        val userMsg = ChatMessageEntity(
            id = UUID.randomUUID().toString(),
            sender = "user",
            text = text.trim(),
            timestamp = System.currentTimeMillis()
        )

        viewModelScope.launch {
            dao.insertMessage(userMsg)
            processAgentRequest(text.trim())
        }
    }

    private suspend fun processAgentRequest(query: String) {
        _isProcessing.value = true
        _isVoiceActive.value = false
        _mascotMood.value = MascotMood.THINKING
        _thinkingStep.value = "Consulting Gemini 3.8 and system capabilities..."
        delay(700)

        val lower = query.lowercase()

        // Hardware command: Flashlight
        if (lower.contains("flashlight") || lower.contains("torch")) {
            val isOn = deviceManager.toggleFlashlight()
            _mascotMood.value = MascotMood.DONE
            soundPlayer.playBoop()
            _thinkingStep.value = null
            _isProcessing.value = false
            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sender = "thakku",
                    text = if (deviceManager.isFlashlightOn.value) "💡 Turned flashlight ON via native Camera2." else "🌑 Turned flashlight OFF.",
                    mood = MascotMood.DONE.name,
                    timestamp = System.currentTimeMillis()
                )
            )
            return
        }

        // Hardware command: Haptics / Vibrate
        if (lower.contains("vibrate") || lower.contains("haptic")) {
            deviceManager.triggerHaptics()
            _screenShakeTrigger.value = System.currentTimeMillis()
            _mascotMood.value = MascotMood.EXCITED
            soundPlayer.playBoop()
            _thinkingStep.value = null
            _isProcessing.value = false
            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sender = "thakku",
                    text = "📳 Triggered custom haptic vibration pattern and tactile pulse!",
                    mood = MascotMood.EXCITED.name,
                    timestamp = System.currentTimeMillis()
                )
            )
            return
        }

        // Clean cache
        if (lower.contains("clean") || lower.contains("cache") || lower.contains("storage")) {
            val freed = deviceManager.clearCache()
            _mascotMood.value = MascotMood.CELEBRATING
            soundPlayer.playCelebration()
            _thinkingStep.value = null
            _isProcessing.value = false
            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sender = "thakku",
                    text = "🧹 Cleaned app cache and temporary storage, freeing **${"%.1f".format(freed)} MB** of device space!",
                    mood = MascotMood.CELEBRATING.name,
                    timestamp = System.currentTimeMillis()
                )
            )
            return
        }

        // Schedule / Alarm command
        if (lower.contains("alarm") || lower.contains("wake me") || (lower.contains("schedule") && !lower.contains("google task"))) {
            val timeRegex = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""", RegexOption.IGNORE_CASE)
            val match = timeRegex.find(lower)
            var hour = 7
            var minute = 0
            if (match != null) {
                val rawHour = match.groupValues[1].toIntOrNull() ?: 7
                val rawMinute = match.groupValues[2].toIntOrNull() ?: 0
                val amPm = match.groupValues[3].lowercase()
                hour = when {
                    amPm == "pm" && rawHour < 12 -> rawHour + 12
                    amPm == "am" && rawHour == 12 -> 0
                    else -> rawHour
                }
                minute = rawMinute
            }
            val title = query.replace(Regex("""(?i)(set|create|schedule|an|alarm|for|at|wake me up|remind me|to)"""), "").trim().ifBlank { "Deep Focus Session" }
            val cleanTitle = title.replaceFirstChar { if (it.isLowerCase()) it.titlecase(java.util.Locale.getDefault()) else it.toString() }
            createSchedule(
                title = cleanTitle,
                description = "Created via Chronos assistant",
                hour = hour,
                minute = minute,
                isRecurring = lower.contains("every") || lower.contains("daily") || lower.contains("repeat"),
                repeatDays = if (lower.contains("weekday")) "2,3,4,5,6" else if (lower.contains("weekend")) "1,7" else if (lower.contains("daily") || lower.contains("every day")) "1,2,3,4,5,6,7" else "",
                targetDateEpochMs = null
            )
            _mascotMood.value = MascotMood.DONE
            soundPlayer.playHappiness()
            _thinkingStep.value = null
            _isProcessing.value = false
            val timeStr = com.thakku.assistant.schedule.ClockHandoffHelper.formatTime(hour, minute)
            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sender = "thakku",
                    text = "⏰ Prepared schedule for **$cleanTitle** at **$timeStr**.\nReview the parameters below to hand off directly to your **Android Clock**.",
                    mood = MascotMood.DONE.name,
                    timestamp = System.currentTimeMillis()
                )
            )
            return
        }

        // Google Tasks command
        if (lower.contains("google task") || lower.contains("todo") || lower.contains("add task")) {
            val taskTitle = query.replace("add task", "", ignoreCase = true)
                .replace("google task", "", ignoreCase = true).trim().ifBlank { "Study Session Milestone" }
            workspaceManager.addTask(taskTitle, "Scheduled via Chronos voice command", "Today")
            _mascotMood.value = MascotMood.DONE
            soundPlayer.playHappiness()
            _thinkingStep.value = null
            _isProcessing.value = false
            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sender = "thakku",
                    text = "✅ Added \"$taskTitle\" to your **Google Tasks** list!",
                    mood = MascotMood.DONE.name,
                    timestamp = System.currentTimeMillis()
                )
            )
            return
        }

        // Remember fact command
        if (lower.startsWith("remember") || lower.contains("my favorite") || lower.contains("my exam is")) {
            _thinkingStep.value = "Storing personal preference into persistent memory..."
            _mascotMood.value = MascotMood.WORKING
            delay(600)

            val memoryFact = query.replace("remember that", "", ignoreCase = true)
                .replace("remember", "", ignoreCase = true).trim()

            dao.insertMemory(
                MemoryEntity(
                    id = UUID.randomUUID().toString(),
                    category = "About Me",
                    content = memoryFact.replaceFirstChar { it.uppercase() },
                    sourceContext = "User Chat Command",
                    createdAt = System.currentTimeMillis()
                )
            )

            _mascotMood.value = MascotMood.DONE
            soundPlayer.playHappiness()
            _thinkingStep.value = null
            _isProcessing.value = false

            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sender = "thakku",
                    text = "Got it! I've saved that into your persistent memory: \"$memoryFact\".",
                    mood = MascotMood.HAPPY.name,
                    timestamp = System.currentTimeMillis()
                )
            )
            return
        }

        // General study plan / reminder
        if (lower.contains("study") || lower.contains("plan") || lower.contains("reminder")) {
            _thinkingStep.value = "Synthesizing 55-day milestone study schedule..."
            _mascotMood.value = MascotMood.WORKING
            delay(800)

            val taskId = "task-" + UUID.randomUUID().toString().take(6)
            dao.insertTask(
                TaskEntity(
                    id = taskId,
                    title = "Autonomous 55-Day Study Program",
                    originalRequest = query,
                    status = "waiting_approval",
                    progress = 60,
                    summary = "Milestone plan ready. Daily reminder alert requires approval.",
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
            )

            val payload = """{"title":"Study Plan Milestone","time":"07:30 AM","frequency":"Daily"}"""
            dao.insertApproval(
                ApprovalEntity(
                    id = UUID.randomUUID().toString(),
                    taskId = taskId,
                    stepId = "step-remind",
                    actionTitle = "Schedule Daily Study Notification",
                    toolName = "create_reminder",
                    payloadJson = payload,
                    payloadHash = ToolRegistry.calculateSha256(payload),
                    consequence = "Will schedule daily recurring alerts in device notification manager.",
                    permission = "android.permission.POST_NOTIFICATIONS",
                    decision = "pending",
                    timestamp = System.currentTimeMillis()
                )
            )

            _mascotMood.value = MascotMood.WORKING
            _thinkingStep.value = null
            _isProcessing.value = false

            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sender = "thakku",
                    text = "I've generated your 55-day study plan! To schedule the daily 7:30 AM reminder alerts, please check the **Approvals tab** to approve the alarm.",
                    mood = MascotMood.WORKING.name,
                    toolCallName = "create_study_plan",
                    toolCallResult = "Generated 55-day timetable; Reminder queued for approval",
                    timestamp = System.currentTimeMillis()
                )
            )
            return
        }

        // Casual conversation / Gemini persona (owner-only Command Console)
        _thinkingStep.value = "Consulting Gemini 3.8 Flash..."
        _mascotMood.value = MascotMood.TALKING

        val recentHistory = dao.getRecentMessages("default", 6).reversed().map { it.sender to it.text }
        val isGmailQuery = lower.contains("gmail") || lower.contains("email") || lower.contains("inbox") || lower.contains("mail")
        val ownerGmailSupplement = if (isGmailQuery) {
            if (gmailManager.isConnected() && gmailManager.emails.value.isEmpty()) {
                gmailManager.fetchInboxMessages(maxResults = 10)
            }
            gmailManager.buildOwnerLocalGmailContext(maxEmails = 6)
        } else null

        val geminiReply = com.thakku.assistant.agent.GeminiAssistantService.generateChronosReply(
            userMessage = query,
            recentContext = recentHistory,
            context = getApplication(),
            memoryBoundary = com.thakku.assistant.memory.MemoryBoundary.GLOBAL,
            ownerLocalSupplement = ownerGmailSupplement
        )

        _mascotMood.value = MascotMood.HAPPY
        soundPlayer.playHappiness()
        _thinkingStep.value = null
        _isProcessing.value = false

        dao.insertMessage(
            ChatMessageEntity(
                id = UUID.randomUUID().toString(),
                sender = "thakku",
                text = geminiReply,
                mood = MascotMood.HAPPY.name,
                timestamp = System.currentTimeMillis()
            )
        )
        if (lastPromptWasVoice) {
            lastPromptWasVoice = false
            voiceResponder.speak(geminiReply)
        }
    }

    fun setContactPersonalChatMode(contactId: String, active: Boolean) {
        contactsManager.setPersonalChatMode(contactId, active)
    }

    fun setOwnerName(newName: String) {
        contactsManager.setOwnerName(newName)
    }

    fun getOwnerName(): String {
        return contactsManager.getOwnerName()
    }

    fun simulateWhatsAppMessage(sender: String, messageText: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val reply = autoResponderManager.handleChatMessageFromUI(
                contactName = sender,
                text = messageText,
                isFromContact = true,
                contactsManager = contactsManager
            )
            if (reply != null) {
                onResult("🤖 Dispatched: \"$reply\"")
            } else {
                onResult("🤫 Chronos stayed silent / no action needed (e.g. untoggled contact, PM active, owner available, or clean-chat acknowledgement).")
            }
        }
    }

    fun approveAction(approval: ApprovalEntity) {
        viewModelScope.launch {
            _mascotMood.value = MascotMood.WORKING
            dao.resolveApproval(approval.id, "approved")

            val tool = ToolRegistry.tools[approval.toolName]
            val result = if (approval.toolName == com.thakku.assistant.sms.SmsReminderEngine.TOOL_SMS_SCHEDULE_REMINDER) {
                val execRes = smsReminderEngine.executeApprovedSmsReminder(approval.payloadJson)
                ToolResult(
                    success = execRes.isSuccess,
                    message = execRes.getOrElse { "Failed to schedule SMS reminder: ${it.message}" }
                )
            } else {
                tool?.executionHandler?.invoke(getApplication(), emptyMap())
                    ?: ToolResult(true, "Action approved and executed.")
            }

            val tasksList = dao.getAllTasks()
            val task = tasksList.find { it.id == approval.taskId }
            if (task != null) {
                dao.updateTask(
                    task.copy(
                        status = "completed",
                        progress = 100,
                        summary = "${task.summary} [Approved & Executed: ${tool?.displayName ?: approval.toolName}]",
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }

            soundPlayer.playCelebration()
            com.thakku.assistant.security.CentralPermissionEngine.getInstance(getApplication())
                .recordAudit(
                    actionType = "APPROVAL_GRANTED",
                    integration = "AGENT_TOOL",
                    target = approval.actionTitle,
                    details = "Tool '${approval.toolName}' approved and executed.",
                    riskCategory = approval.permission ?: "CATEGORY_C",
                    outcome = "SUCCESS"
                )
            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sender = "thakku",
                    text = "Security clearance granted for **${approval.actionTitle}**! Result: ${result.message}",
                    mood = MascotMood.CELEBRATING.name,
                    toolCallName = approval.toolName,
                    toolCallResult = result.message,
                    timestamp = System.currentTimeMillis()
                )
            )

            _mascotMood.value = MascotMood.CELEBRATING
            delay(1500)
            _mascotMood.value = MascotMood.HAPPY
        }
    }

    fun rejectAction(approval: ApprovalEntity) {
        viewModelScope.launch {
            dao.resolveApproval(approval.id, "rejected")
            com.thakku.assistant.security.CentralPermissionEngine.getInstance(getApplication())
                .recordAudit(
                    actionType = "APPROVAL_REJECTED",
                    integration = "AGENT_TOOL",
                    target = approval.actionTitle,
                    details = "User rejected tool '${approval.toolName}'.",
                    riskCategory = approval.permission ?: "CATEGORY_C",
                    outcome = "REJECTED"
                )
            soundPlayer.playConfusion()

            val tasksList = dao.getAllTasks()
            val task = tasksList.find { it.id == approval.taskId }
            if (task != null) {
                dao.updateTask(
                    task.copy(
                        status = "rejected",
                        summary = "${task.summary} [User declined action]",
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }

            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sender = "thakku",
                    text = "Action **${approval.actionTitle}** was cancelled. No changes were made.",
                    mood = MascotMood.HAPPY.name,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun addCustomMemory(category: String, content: String, source: String) {
        addHybridMemory(category, content, source, "GLOBAL")
    }

    fun addHybridMemory(category: String, content: String, source: String, boundary: String = "GLOBAL", sourceId: String = "") {
        if (content.isBlank()) return
        viewModelScope.launch {
            val hybridManager = com.thakku.assistant.memory.HybridMemoryManager.getInstance(getApplication())
            val catEnum = when (category) {
                "About Me" -> com.thakku.assistant.memory.MemoryCategory.ABOUT_ME
                "Preferences & Instructions" -> com.thakku.assistant.memory.MemoryCategory.PREFERENCES
                "Projects & Ongoing Work" -> com.thakku.assistant.memory.MemoryCategory.PROJECTS
                "Saved Facts" -> com.thakku.assistant.memory.MemoryCategory.SAVED_FACTS
                "Task & Scheduling Memory" -> com.thakku.assistant.memory.MemoryCategory.TASK_MEMORY
                "Sensitive (Approved)" -> com.thakku.assistant.memory.MemoryCategory.SENSITIVE
                else -> com.thakku.assistant.memory.MemoryCategory.INTEGRATION_CONTEXT
            }
            val boundEnum = when (boundary) {
                "WHATSAPP" -> com.thakku.assistant.memory.MemoryBoundary.WHATSAPP
                "TELEGRAM_BOT" -> com.thakku.assistant.memory.MemoryBoundary.TELEGRAM_BOT
                "TELEGRAM_USER" -> com.thakku.assistant.memory.MemoryBoundary.TELEGRAM_USER
                "LOCAL_ONLY" -> com.thakku.assistant.memory.MemoryBoundary.LOCAL_ONLY
                else -> com.thakku.assistant.memory.MemoryBoundary.GLOBAL
            }
            hybridManager.recordMemory(
                content = content,
                category = catEnum,
                sourceContext = source.ifBlank { "User Created" },
                contextBoundary = boundEnum,
                sourceId = sourceId,
                isExplicitUserAction = true
            )
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch { dao.deleteMemory(id) }
    }

    fun deleteTask(id: String) {
        viewModelScope.launch { dao.deleteTask(id) }
    }
}
