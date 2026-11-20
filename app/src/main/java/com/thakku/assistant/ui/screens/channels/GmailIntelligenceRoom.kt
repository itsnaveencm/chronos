package com.thakku.assistant.ui.screens.channels

import android.app.Activity
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.gmail.GmailAuthStatus
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ChronosTextStyles
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import com.thakku.assistant.workspace.GmailItem
import kotlinx.coroutines.launch

/**
 * Channels -> Gmail Intelligence Room
 *
 * Wired directly to GmailIntegrationManager:
 * - Connected Google account card with OAuth token health badge (`gmail.readonly`)
 * - Inbox scan toggle & priority sender filters
 * - Decoded plain-text Parsed Email Summaries (from GmailMimeParser), strictly LOCAL_ONLY isolated
 */
@Composable
fun GmailIntelligenceRoom(
    viewModel: ThakkuViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gmailManager = viewModel.gmailManager

    val authStatus by gmailManager.authStatus.collectAsState()
    val accountEmail by gmailManager.accountEmail.collectAsState()
    val emails by gmailManager.emails.collectAsState()
    val isSyncing by gmailManager.isSyncing.collectAsState()
    val lastSyncError by gmailManager.lastSyncError.collectAsState()
    val pendingConsent by gmailManager.pendingConsentIntent.collectAsState()

    val prefs = remember { context.getSharedPreferences("chronos_gmail_room_prefs", Context.MODE_PRIVATE) }
    var inboxScanEnabled by remember { mutableStateOf(prefs.getBoolean("inbox_scan_enabled", true)) }
    var selectedFilter by remember { mutableStateOf("All") }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var selectedEmail by remember { mutableStateOf<GmailItem?>(null) }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                val res = gmailManager.handleConsentActivityResult(result.data)
                statusNotice = if (res.isSuccess) "Synced ${res.getOrNull()?.size ?: 0} live emails."
                else res.exceptionOrNull()?.message
            }
        } else {
            gmailManager.consumePendingConsentIntent()
            statusNotice = "Google OAuth consent cancelled."
        }
    }

    LaunchedEffect(pendingConsent) {
        val intent = pendingConsent
        if (intent != null) {
            runCatching {
                consentLauncher.launch(IntentSenderRequest.Builder(intent.intentSender).build())
            }.onFailure {
                gmailManager.consumePendingConsentIntent()
                statusNotice = "Unable to open Google OAuth consent screen."
            }
        }
    }

    val filterOptions = listOf("All", "Unread", "Academic & Deadlines", "Travel & Alerts")
    val filteredEmails = remember(emails, selectedFilter) {
        when (selectedFilter) {
            "Unread" -> emails.filter { it.isUnread }
            "Academic & Deadlines" -> emails.filter {
                val blob = "${it.sender} ${it.subject} ${it.body}"
                Regex("""(?i)\b(exam|deadline|assignment|university|prof|submit|due|schedule)\b""").containsMatchIn(blob)
            }
            "Travel & Alerts" -> emails.filter {
                val blob = "${it.sender} ${it.subject} ${it.body}"
                Regex("""(?i)\b(flight|train|boarding|booking|ticket|appointment|clinic|urgent)\b""").containsMatchIn(blob)
            }
            else -> emails
        }
    }

    // Decoded plain-text email reader dialog
    selectedEmail?.let { mail ->
        AlertDialog(
            onDismissRequest = { selectedEmail = null },
            containerColor = ThakkuColors.BentoSurface,
            titleContentColor = ThakkuColors.TextPrimary,
            textContentColor = ThakkuColors.TitaniumSilver,
            modifier = Modifier.border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(20.dp)),
            title = {
                Column {
                    Text(mail.subject, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.TextPrimary)
                    Text("${mail.sender} <${mail.senderEmail}>", fontSize = 11.sp, color = ThakkuColors.TitaniumMuted)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChronosStatusPill(text = "LOCAL-ONLY ISOLATED • READ-ONLY", isHighlight = true)
                    Text(
                        text = mail.body.ifBlank { mail.snippet },
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = ThakkuColors.TextPrimary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedEmail = null }) {
                    Text("Close", color = ThakkuColors.MutedLavender, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    AtmosphericBackground(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("gmail_intelligence_room"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "gmail_header") {
                ChronosPageHeader(
                    title = "Gmail Intelligence",
                    subtitle = "Channels → Gmail Read-Only",
                    onBack = onBack,
                    backTestTag = "gmail_room_back"
                )
            }

            // Connected Account & OAuth Health Card
            item(key = "gmail_oauth_card") {
                BentoCard(isHighlighted = authStatus == GmailAuthStatus.TOKEN_VALID) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "GOOGLE OAUTH 2.0",
                                style = ChronosTextStyles.dotCardTitle.copy(color = ThakkuColors.MutedLavender)
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = accountEmail ?: "Not Connected",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ThakkuColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        ChronosStatusPill(
                            text = if (authStatus == GmailAuthStatus.TOKEN_VALID) "gmail.readonly Active" else authStatus.label,
                            isHighlight = authStatus == GmailAuthStatus.TOKEN_VALID,
                            isAlert = authStatus == GmailAuthStatus.TOKEN_EXPIRED || authStatus == GmailAuthStatus.ERROR
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Strictly read-only scope. Decoded digests stay in owner LOCAL_ONLY memory and are never shared with WhatsApp or Telegram contacts.",
                        fontSize = 11.5.sp,
                        color = ThakkuColors.TitaniumMuted,
                        lineHeight = 16.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassButton(
                            onClick = {
                                scope.launch {
                                    val res = if (authStatus == GmailAuthStatus.TOKEN_VALID) {
                                        gmailManager.fetchInboxMessages()
                                    } else {
                                        gmailManager.connectAndSync()
                                    }
                                    statusNotice = if (res.isSuccess) "Synced ${res.getOrNull()?.size ?: 0} emails."
                                    else res.exceptionOrNull()?.message
                                }
                            },
                            enabled = !isSyncing,
                            isPrimary = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("gmail_connect_sync_button")
                        ) {
                            Text(
                                text = when {
                                    isSyncing -> "Syncing..."
                                    authStatus == GmailAuthStatus.TOKEN_VALID -> "Sync Inbox"
                                    else -> "Connect Gmail"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = ThakkuColors.MutedLavender
                            )
                        }

                        if (authStatus != GmailAuthStatus.DISCONNECTED) {
                            GlassButton(
                                onClick = {
                                    gmailManager.disconnect()
                                    statusNotice = "Gmail disconnected & encrypted token wiped."
                                },
                                isPrimary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Disconnect", fontSize = 12.sp, color = ThakkuColors.TitaniumSilver)
                            }
                        }
                    }

                    val err = statusNotice ?: lastSyncError
                    if (!err.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = err, fontSize = 11.5.sp, color = ThakkuColors.MutedLavender)
                    }
                }
            }

            // Inbox Scan Toggle & Priority Sender Filters
            item(key = "gmail_controls_card") {
                BentoCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Background Inbox Digest Scan",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ThakkuColors.TextPrimary
                            )
                            Text(
                                text = "Silently refreshes token & indexes unread summaries locally",
                                fontSize = 11.sp,
                                color = ThakkuColors.TitaniumMuted
                            )
                        }
                        Switch(
                            checked = inboxScanEnabled,
                            onCheckedChange = {
                                inboxScanEnabled = it
                                prefs.edit().putBoolean("inbox_scan_enabled", it).apply()
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ThakkuColors.AmoledBlack,
                                checkedTrackColor = ThakkuColors.MutedLavender
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filterOptions) { filter ->
                            val selected = selectedFilter == filter
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50.dp))
                                    .background(if (selected) ThakkuColors.MutedLavenderTint else ThakkuColors.BentoSurfaceElevated)
                                    .border(
                                        1.dp,
                                        if (selected) ThakkuColors.MutedLavenderBorder else ThakkuColors.BentoBorder,
                                        RoundedCornerShape(50.dp)
                                    )
                                    .clickable { selectedFilter = filter }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = filter,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) ThakkuColors.MutedLavender else ThakkuColors.TitaniumMuted
                                )
                            }
                        }
                    }
                }
            }

            item(key = "gmail_list_header") {
                ChronosSectionHeader(title = "PARSED EMAIL SUMMARIES (${filteredEmails.size})")
            }

            if (filteredEmails.isEmpty()) {
                item(key = "gmail_empty") {
                    ChronosEmptyState(
                        icon = Icons.Default.MarkEmailRead,
                        title = if (authStatus == GmailAuthStatus.TOKEN_VALID) "No Matching Emails" else "Connect Gmail to View Live Digests",
                        subtitle = "Parsed plain-text summaries from Gmail REST API v1 will appear here with zero hardcoded sample data."
                    )
                }
            } else {
                items(filteredEmails, key = { it.id }) { mail ->
                    BentoCard(
                        onClick = {
                            gmailManager.markEmailReadLocally(mail.id)
                            selectedEmail = mail
                        },
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = mail.sender,
                                fontSize = 13.sp,
                                fontWeight = if (mail.isUnread) FontWeight.Bold else FontWeight.Medium,
                                color = ThakkuColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = mail.timestamp,
                                fontSize = 11.sp,
                                color = ThakkuColors.TitaniumMuted
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = mail.subject,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (mail.isUnread) ThakkuColors.MutedLavender else ThakkuColors.TitaniumSilver,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = mail.body.ifBlank { mail.snippet }.replace("\n", " "),
                            fontSize = 12.sp,
                            color = ThakkuColors.TitaniumMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}
