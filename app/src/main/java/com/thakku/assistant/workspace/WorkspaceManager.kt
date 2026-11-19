package com.thakku.assistant.workspace

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class GoogleTaskItem(
    val id: String,
    val title: String,
    val notes: String = "",
    val dueDate: String = "Today",
    val isCompleted: Boolean = false
)

data class GmailItem(
    val id: String,
    val sender: String,
    val senderEmail: String,
    val subject: String,
    val snippet: String,
    val body: String,
    val timestamp: String,
    val isUnread: Boolean = true,
    val threadId: String = ""
)

data class CalendarEventItem(
    val id: String,
    val title: String,
    val description: String,
    val location: String,
    val time: String,
    val date: String,
    val colorHex: Long = 0xFF254D3A
)

data class SpreadsheetItem(
    val id: String,
    val title: String,
    val lastModified: String,
    val columns: List<String>,
    val rows: MutableList<List<String>>
)

data class KeepChecklistItem(
    val text: String,
    val isChecked: Boolean = false
)

data class KeepNoteItem(
    val id: String,
    val title: String,
    val content: String,
    val colorName: String,
    val colorHex: Long,
    val isChecklist: Boolean = false,
    val checklistItems: List<KeepChecklistItem> = emptyList()
)

data class GoogleUserProfile(
    val name: String = "Naveen",
    val email: String = "cmnaveeen@gmail.com",
    val isSignedIn: Boolean = true
)

class WorkspaceManager {
    private val _userProfile = MutableStateFlow(GoogleUserProfile())
    val userProfile: StateFlow<GoogleUserProfile> = _userProfile.asStateFlow()

    // 1. Google Tasks
    private val _tasks = MutableStateFlow(
        listOf(
            GoogleTaskItem(
                id = "gt-1",
                title = "Review Physics Milestone 1 syllabus",
                notes = "Focus on thermodynamics and wave optics chapters",
                dueDate = "Today, 5:00 PM",
                isCompleted = false
            ),
            GoogleTaskItem(
                id = "gt-2",
                title = "Submit project proposal draft",
                notes = "Includes system architecture and hardware schematic",
                dueDate = "Tomorrow",
                isCompleted = false
            ),
            GoogleTaskItem(
                id = "gt-3",
                title = "Confirm Android Studio SDK 36 emulator setup",
                notes = "Pre-cache Robolectric SDK 34 jars",
                dueDate = "Completed",
                isCompleted = true
            )
        )
    )
    val tasks: StateFlow<List<GoogleTaskItem>> = _tasks.asStateFlow()

    // 2. Gmail (Populated exclusively via real OAuth 2.0 gmail.readonly sync in GmailIntegrationManager)
    private val _emails = MutableStateFlow<List<GmailItem>>(emptyList())
    val emails: StateFlow<List<GmailItem>> = _emails.asStateFlow()

    // 3. Calendar
    private val _events = MutableStateFlow(
        listOf(
            CalendarEventItem(
                id = "cal-1",
                title = "Thakku Sprint Demo & Hardware Review",
                description = "Demonstration of flashlight torch, haptics, and Workspace sync",
                location = "Google Meet",
                time = "11:00 AM - 12:00 PM",
                date = "Today",
                colorHex = 0xFF254D3A
            ),
            CalendarEventItem(
                id = "cal-2",
                title = "Physics Lab Prep Block",
                description = "Morning revision session with Thakku study timer",
                location = "Main Library Floor 3",
                time = "2:30 PM - 4:00 PM",
                date = "Tomorrow",
                colorHex = 0xFF3D6147
            ),
            CalendarEventItem(
                id = "cal-3",
                title = "Semester Examination Kickoff",
                description = "Day 1 of final examinations cycle",
                location = "Hall B",
                time = "9:00 AM - 12:00 PM",
                date = "Dec 15, 2026",
                colorHex = 0xFFE09F3E
            )
        )
    )
    val events: StateFlow<List<CalendarEventItem>> = _events.asStateFlow()

    // 4. Sheets & Drive
    private val _spreadsheets = MutableStateFlow(
        listOf(
            SpreadsheetItem(
                id = "sheet-1",
                title = "Thakku 55-Day Milestone Tracker.xlsx",
                lastModified = "Modified 1h ago",
                columns = listOf("Day", "Subject", "Milestone", "Status"),
                rows = mutableListOf(
                    listOf("Day 1–15", "Mechanics & Calculus", "Core Concepts & Formulas", "Completed"),
                    listOf("Day 16–30", "Electromagnetism", "Problem Set & Mock 1", "In Progress"),
                    listOf("Day 31–45", "Optics & Thermodynamics", "Past Year Papers", "Pending"),
                    listOf("Day 46–55", "Full Syllabus Revision", "Timed Mock Exams", "Pending")
                )
            ),
            SpreadsheetItem(
                id = "sheet-2",
                title = "Weekly Study Hours & Efficiency.xlsx",
                lastModified = "Modified yesterday",
                columns = listOf("Date", "Hours Studied", "Focus Score", "Notes"),
                rows = mutableListOf(
                    listOf("Nov 01", "4.5 hrs", "92%", "Early morning session"),
                    listOf("Nov 02", "5.0 hrs", "88%", "Completed Physics set"),
                    listOf("Nov 03", "3.5 hrs", "95%", "High retention")
                )
            )
        )
    )
    val spreadsheets: StateFlow<List<SpreadsheetItem>> = _spreadsheets.asStateFlow()

    // 5. Keep Notes
    private val _notes = MutableStateFlow(
        listOf(
            KeepNoteItem(
                id = "kn-1",
                title = "Morning Routine Guidelines",
                content = "• Wake at 5:45 AM\n• Hydrate & stretch\n• Thakku 6:00 AM focus study block\n• No notifications during deep focus",
                colorName = "Yellow",
                colorHex = 0xFFFFF8E1,
                isChecklist = false
            ),
            KeepNoteItem(
                id = "kn-2",
                title = "Semester Prep Checklist",
                content = "",
                colorName = "Mint",
                colorHex = 0xFFE8F5E9,
                isChecklist = true,
                checklistItems = listOf(
                    KeepChecklistItem("Print formula sheet", isChecked = true),
                    KeepChecklistItem("Organize lecture PDFs into folders", isChecked = true),
                    KeepChecklistItem("Confirm hall ticket registration", isChecked = false),
                    KeepChecklistItem("Set Thakku 7 AM daily alert", isChecked = false)
                )
            ),
            KeepNoteItem(
                id = "kn-3",
                title = "AI Studio Applet Architecture",
                content = "Thakku integrates Virtual Pet Mode, Device Control, Workspace Suite, and Maps Platform into a unified native experience.",
                colorName = "Teal",
                colorHex = 0xFFE0F2F1,
                isChecklist = false
            )
        )
    )
    val notes: StateFlow<List<KeepNoteItem>> = _notes.asStateFlow()

    // Action Handlers
    fun toggleTask(taskId: String) {
        _tasks.value = _tasks.value.map {
            if (it.id == taskId) it.copy(isCompleted = !it.isCompleted) else it
        }
    }

    fun addTask(title: String, notes: String, due: String) {
        val newTask = GoogleTaskItem(
            id = "gt-" + UUID.randomUUID().toString().take(6),
            title = title,
            notes = notes,
            dueDate = due.ifBlank { "Today" }
        )
        _tasks.value = listOf(newTask) + _tasks.value
    }

    fun deleteTask(taskId: String) {
        _tasks.value = _tasks.value.filter { it.id != taskId }
    }

    fun sendEmail(to: String, subject: String, body: String) {
        val newEmail = GmailItem(
            id = "gm-" + UUID.randomUUID().toString().take(6),
            sender = "Me",
            senderEmail = _userProfile.value.email,
            subject = subject,
            snippet = body.take(60),
            body = body,
            timestamp = "Just now",
            isUnread = false
        )
        _emails.value = listOf(newEmail) + _emails.value
    }

    fun markEmailRead(id: String) {
        _emails.value = _emails.value.map {
            if (it.id == id) it.copy(isUnread = false) else it
        }
    }

    fun addCalendarEvent(title: String, desc: String, loc: String, time: String, date: String) {
        val event = CalendarEventItem(
            id = "cal-" + UUID.randomUUID().toString().take(6),
            title = title,
            description = desc,
            location = loc.ifBlank { "Google Meet" },
            time = time.ifBlank { "10:00 AM - 11:00 AM" },
            date = date.ifBlank { "Tomorrow" },
            colorHex = 0xFF254D3A
        )
        _events.value = listOf(event) + _events.value
    }

    fun addSpreadsheetRow(sheetId: String, newRow: List<String>) {
        _spreadsheets.value = _spreadsheets.value.map { sheet ->
            if (sheet.id == sheetId) {
                val updatedRows = sheet.rows.toMutableList().apply { add(newRow) }
                sheet.copy(rows = updatedRows)
            } else sheet
        }
    }

    fun addKeepNote(title: String, content: String, colorName: String, colorHex: Long) {
        val note = KeepNoteItem(
            id = "kn-" + UUID.randomUUID().toString().take(6),
            title = title,
            content = content,
            colorName = colorName,
            colorHex = colorHex
        )
        _notes.value = listOf(note) + _notes.value
    }

    fun toggleChecklistItem(noteId: String, index: Int) {
        _notes.value = _notes.value.map { note ->
            if (note.id == noteId && note.isChecklist) {
                val updated = note.checklistItems.mapIndexed { idx, item ->
                    if (idx == index) item.copy(isChecked = !item.isChecked) else item
                }
                note.copy(checklistItems = updated)
            } else note
        }
    }

    fun toggleGoogleSignIn() {
        val current = _userProfile.value
        _userProfile.value = current.copy(isSignedIn = !current.isSignedIn)
    }
}
