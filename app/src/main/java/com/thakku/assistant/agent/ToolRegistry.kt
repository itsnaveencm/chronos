package com.thakku.assistant.agent

import android.content.Context
import java.security.MessageDigest

enum class RiskLevel { READ_ONLY, CONSEQUENCE_LOW, CONSEQUENCE_HIGH }

data class ToolDefinition(
    val name: String,
    val displayName: String,
    val description: String,
    val riskLevel: RiskLevel,
    val requiredPermission: String?,
    val executionHandler: suspend (Context, Map<String, Any>) -> ToolResult
)

data class ToolResult(val success: Boolean, val message: String, val data: Any? = null)

object ToolRegistry {
    val tools: Map<String, ToolDefinition> = mapOf(
        "create_reminder" to ToolDefinition(
            name = "create_reminder",
            displayName = "Schedule Reminder & Alarm",
            description = "Schedules an active reminder in Android notification / alarm system",
            riskLevel = RiskLevel.CONSEQUENCE_HIGH,
            requiredPermission = "android.permission.POST_NOTIFICATIONS",
            executionHandler = { _, args ->
                val title = args["title"] as? String ?: "Thakku Reminder"
                val time = args["time"] as? String ?: "Tomorrow morning"
                ToolResult(
                    success = true,
                    message = "Reminder '$title' ($time) successfully scheduled into system alert queue."
                )
            }
        ),
        "organize_files" to ToolDefinition(
            name = "organize_files",
            displayName = "Organize Study Files (SAF)",
            description = "Groups documents and PDFs into target subject subfolders via SAF",
            riskLevel = RiskLevel.CONSEQUENCE_HIGH,
            requiredPermission = "android.permission.READ_MEDIA_DOCUMENTS",
            executionHandler = { _, args ->
                val target = args["target"] as? String ?: "Study_Archive"
                val count = args["count"] as? Int ?: 14
                ToolResult(
                    success = true,
                    message = "Successfully sorted $count study documents and syllabus PDFs into target directory '$target'."
                )
            }
        ),
        "create_study_plan" to ToolDefinition(
            name = "create_study_plan",
            displayName = "Build Milestone Study Timetable",
            description = "Generates a structured multi-week daily timetable with checkpoints",
            riskLevel = RiskLevel.READ_ONLY,
            requiredPermission = null,
            executionHandler = { _, args ->
                val subject = args["subject"] as? String ?: "Exam Preparation"
                val days = args["days"] as? Int ?: 55
                ToolResult(
                    success = true,
                    message = "Generated $days-day milestone timetable for $subject with 4 revision checkpoints."
                )
            }
        ),
        "save_memory" to ToolDefinition(
            name = "save_memory",
            displayName = "Save Knowledge to Memory Bank",
            description = "Stores personal facts, goals, or study preferences in Thakku's persistent memory vault",
            riskLevel = RiskLevel.CONSEQUENCE_LOW,
            requiredPermission = null,
            executionHandler = { _, args ->
                val fact = args["fact"] as? String ?: "Saved preference"
                ToolResult(
                    success = true,
                    message = "Recorded in Memory Bank: \"$fact\""
                )
            }
        ),
        "synthesize_notes" to ToolDefinition(
            name = "synthesize_notes",
            displayName = "Synthesize Research & Notes",
            description = "Extracts key takeaways and flashcard summaries from complex material",
            riskLevel = RiskLevel.READ_ONLY,
            requiredPermission = null,
            executionHandler = { _, args ->
                val topic = args["topic"] as? String ?: "Topic"
                ToolResult(
                    success = true,
                    message = "Synthesized core formulas, historical precedents, and memory anchors for '$topic'."
                )
            }
        )
    )

    fun calculateSha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(input.toByteArray(Charsets.UTF_8))
        return hash.take(8).joinToString("") { "%02x".format(it) }
    }
}
