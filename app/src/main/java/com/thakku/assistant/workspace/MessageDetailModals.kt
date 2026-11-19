package com.thakku.assistant.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.platform.testTag
import com.thakku.assistant.ui.theme.ThakkuColors
import kotlinx.coroutines.launch

@Composable
fun GmailDetailModal(
    email: GmailItem?,
    onDismiss: () -> Unit,
    onSendReply: (String) -> Unit
) {
    if (email == null) return

    var replyText by remember { mutableStateOf("") }
    val smartReplies = listOf("Thanks, received!", "I'll review and get back to you shortly.", "Confirmed for tomorrow!")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ThakkuColors.GlassSurfaceDark,
        titleContentColor = ThakkuColors.TextPrimary,
        textContentColor = ThakkuColors.TextSecondary,
        modifier = Modifier.border(1.dp, ThakkuColors.SpecularGlassBorderBrush, RoundedCornerShape(24.dp)),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0x33FFFFFF)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(email.sender.take(1), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Column {
                        Text(email.sender, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(email.senderEmail, fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                    }
                }
                Text(email.timestamp, fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Subject
                Text(
                    text = email.subject,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp)
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Full Body Scroll
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    item {
                        Text(
                            text = email.body,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Smart AI Replies
                Text(
                    text = "AI Suggested Replies:",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = ThakkuColors.FrostedWhite)
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(smartReplies) { reply ->
                        SuggestionChip(
                            onClick = { replyText = reply },
                            label = { Text(reply, fontSize = 11.sp) }
                        )
                    }
                }

                // Reply Input
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        placeholder = { Text("Write a reply...") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(20.dp),
                        singleLine = true
                    )
                    IconButton(
                        onClick = {
                            if (replyText.isNotBlank()) {
                                onSendReply(replyText)
                                replyText = ""
                                onDismiss()
                            }
                        },
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0x33FFFFFF))
                    ) {
                        Icon(Icons.Default.Send, contentDescription = "Send Reply", tint = Color.White)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun WhatsAppDetailModal(
    message: WhatsAppMessageItem?,
    contactsManager: ContactsManager,
    autoResponder: AutoResponderManager,
    onDismiss: () -> Unit
) {
    if (message == null) return

    val coroutineScope = rememberCoroutineScope()
    val allMessages by autoResponder.whatsAppMessages.collectAsState()
    val currentThread = remember(allMessages, message.contactName) {
        allMessages.find { it.contactName.equals(message.contactName, ignoreCase = true) } ?: message
    }

    val contacts by contactsManager.contacts.collectAsState()
    val currentContact = remember(contacts, message.contactName) {
        contactsManager.findContact(message.contactName)
    }

    val isContactAuthorized = currentContact?.isAutoReplyEnabled ?: contactsManager.isAutoReplyToAllEnabled()
    val isPersonalChatActive = currentContact?.isPersonalChatActive ?: false

    var inputMessageText by remember { mutableStateOf("") }
    var sendAsRole by remember { mutableStateOf("CONTACT") } // "CONTACT" (testing bot) vs "OWNER" (replying personally)
    var isBotTyping by remember { mutableStateOf(false) }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    // Auto-scroll to latest message
    LaunchedEffect(currentThread.conversation.size, isBotTyping) {
        if (currentThread.conversation.isNotEmpty()) {
            listState.animateScrollToItem(currentThread.conversation.size - 1)
        }
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFFECE5DD) // Authentic WhatsApp wallpaper background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // WhatsApp Brand Top App Bar
                Surface(
                    color = Color(0xFF075E54),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                            }

                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            !isContactAuthorized -> Color.Gray
                                            isPersonalChatActive -> ThakkuColors.Amber
                                            else -> Color(0x4DFFFFFF)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    currentThread.contactName.take(1).uppercase(),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                            }

                            Column {
                                Text(
                                    text = currentThread.contactName,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1
                                )
                                Text(
                                    text = when {
                                        isBotTyping -> "typing..."
                                        !isContactAuthorized -> "Offline (Muted in Thakku)"
                                        isPersonalChatActive -> "Online • 👤 Personal Chat Mode (Thakku Silent)"
                                        else -> "Online • 🤖 Thakku Bot Active (Q&A)"
                                    },
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }

                        // Quick Toggle between Personal Mode and Bot Mode
                        if (currentContact != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isPersonalChatActive) ThakkuColors.Amber else Color(0x33FFFFFF),
                                modifier = Modifier.clickable {
                                    contactsManager.setPersonalChatMode(currentContact.id, !isPersonalChatActive)
                                }
                            ) {
                                Text(
                                    text = if (isPersonalChatActive) "Resume Bot" else "Personal",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Chat Messages Feed
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        // Encryption / AI Bot Security Banner
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFFFF9C4),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFF795548), modifier = Modifier.size(14.dp))
                                Text(
                                    "Messages are processed by Thakku AI Personal Assistant (Gemini 3.8). Ask any question or request personal chat with owner.",
                                    fontSize = 10.sp,
                                    color = Color(0xFF5D4037)
                                )
                            }
                        }
                    }

                    items(currentThread.conversation, key = { it.id }) { chat ->
                        if (chat.isIncoming) {
                            // Incoming Message Bubble (from contact, on left)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Start
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(topStart = 0.dp, topEnd = 12.dp, bottomEnd = 12.dp, bottomStart = 12.dp),
                                    color = Color.White,
                                    shadowElevation = 1.dp,
                                    modifier = Modifier.widthIn(max = 290.dp)
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text(
                                            text = chat.sender,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = Color(0xFF075E54)
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = chat.text,
                                            fontSize = 13.sp,
                                            lineHeight = 18.sp,
                                            color = Color.Black
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = chat.timestamp,
                                            fontSize = 9.sp,
                                            color = Color.Gray,
                                            modifier = Modifier.align(Alignment.End)
                                        )
                                    }
                                }
                            }
                        } else {
                            // Outgoing / Thakku Bot Reply Bubble (on right)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(topStart = 12.dp, topEnd = 0.dp, bottomEnd = 12.dp, bottomStart = 12.dp),
                                    color = if (chat.isHandoverNotice) Color(0xFFFFF3E0) else Color(0xFFDCF8C6),
                                    shadowElevation = 1.dp,
                                    modifier = Modifier.widthIn(max = 300.dp)
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        if (chat.isBotReply) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.SmartToy,
                                                    contentDescription = null,
                                                    tint = if (chat.isHandoverNotice) ThakkuColors.Amber else ThakkuColors.FrostedWhite,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = if (chat.isHandoverNotice) "Thakku • Personal Handover" else "Thakku AI Assistant",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 10.sp,
                                                    color = if (chat.isHandoverNotice) ThakkuColors.Charcoal else Color(0xFF22262D)
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                        }

                                        Text(
                                            text = chat.text,
                                            fontSize = 13.sp,
                                            lineHeight = 18.sp,
                                            color = Color.Black
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Row(
                                            modifier = Modifier.align(Alignment.End),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = chat.timestamp,
                                                fontSize = 9.sp,
                                                color = Color.Gray
                                            )
                                            Icon(
                                                Icons.Default.DoneAll,
                                                contentDescription = "Read",
                                                tint = Color(0xFF34B7F1), // WhatsApp blue double checkmark
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Live "Thakku is typing..." Bubble
                    if (isBotTyping) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xFFF0F1F5),
                                    modifier = Modifier.padding(start = 40.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            color = Color(0xFF22262D),
                                            strokeWidth = 2.dp
                                        )
                                        Text(
                                            "Thakku is thinking & generating reply with Gemini...",
                                            fontSize = 11.sp,
                                            color = Color(0xFF22262D),
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick Prompt Suggestions Bar
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White.copy(alpha = 0.9f))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        Text(
                            "Try:",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Gray,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    val suggestions = listOf(
                        "❓ What is photosynthesis?" to "What is photosynthesis and how does it work?",
                        "❓ Write palindrome code" to "Can you write a python function to check if a string is palindrome?",
                        "💬 Talk to him personally" to "Hey, I need to talk to ${contactsManager.getOwnerName()} personally.",
                        "💬 Are you free for a call?" to "Are you free for a call at 5 PM?",
                        "🔄 Resume Bot (#ai)" to "#ai"
                    )
                    items(suggestions) { (label, query) ->
                        SuggestionChip(
                            onClick = {
                                inputMessageText = query
                                sendAsRole = "CONTACT"
                            },
                            label = { Text(label, fontSize = 10.sp) }
                        )
                    }
                }

                // Interactive Input & Role Bar
                Surface(
                    color = Color.White,
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Role Selector Tab (Send as Contact to test Thakku Bot vs Send as Owner)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (sendAsRole == "CONTACT")
                                    "Testing Bot: Sending as ${currentThread.contactName} (Thakku will reply)"
                                else
                                    "Owner Mode: Sending as You (${contactsManager.getOwnerName()})",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (sendAsRole == "CONTACT") Color(0xFF075E54) else ThakkuColors.Charcoal
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                FilterChip(
                                    selected = sendAsRole == "CONTACT",
                                    onClick = { sendAsRole = "CONTACT" },
                                    label = { Text("As Contact", fontSize = 9.sp) }
                                )
                                FilterChip(
                                    selected = sendAsRole == "OWNER",
                                    onClick = { sendAsRole = "OWNER" },
                                    label = { Text("As Owner", fontSize = 9.sp) }
                                )
                            }
                        }

                        // Input field and send button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = inputMessageText,
                                onValueChange = { inputMessageText = it },
                                placeholder = {
                                    Text(
                                        if (sendAsRole == "CONTACT")
                                            "Ask any question or talk to Thakku..."
                                        else
                                            "Type personal message as owner..."
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("whatsapp_chat_input"),
                                shape = RoundedCornerShape(24.dp),
                                maxLines = 3
                            )

                            FilledIconButton(
                                onClick = {
                                    val textToSend = inputMessageText.trim()
                                    if (textToSend.isNotBlank()) {
                                        inputMessageText = ""
                                        coroutineScope.launch {
                                            if (sendAsRole == "CONTACT") {
                                                isBotTyping = true
                                                autoResponder.handleChatMessageFromUI(
                                                    contactName = currentThread.contactName,
                                                    text = textToSend,
                                                    isFromContact = true,
                                                    contactsManager = contactsManager
                                                )
                                                isBotTyping = false
                                            } else {
                                                autoResponder.sendWhatsAppReply(
                                                    contactName = currentThread.contactName,
                                                    replyText = textToSend
                                                )
                                            }
                                        }
                                    }
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0x33FFFFFF)),
                                modifier = Modifier
                                    .size(46.dp)
                                    .testTag("whatsapp_chat_send_btn")
                            ) {
                                Icon(Icons.Default.Send, contentDescription = "Send", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SmsDetailModal(
    sms: SmsMessageItem?,
    onDismiss: () -> Unit,
    onSendReply: (String) -> Unit
) {
    if (sms == null) return

    var replyText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ThakkuColors.GlassSurfaceDark,
        titleContentColor = ThakkuColors.TextPrimary,
        textContentColor = ThakkuColors.TextSecondary,
        modifier = Modifier.border(1.dp, ThakkuColors.SpecularGlassBorderBrush, RoundedCornerShape(24.dp)),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(ThakkuColors.SoftBlue),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Message, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text(sms.senderName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("SMS • ${sms.senderPhone}", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 350.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(sms.conversation) { (isIncoming, text) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isIncoming) Arrangement.Start else Arrangement.End
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isIncoming) MaterialTheme.colorScheme.surfaceVariant else Color(0xCC292C31),
                                modifier = Modifier.widthIn(max = 240.dp)
                            ) {
                                Text(
                                    text = text,
                                    color = if (isIncoming) MaterialTheme.colorScheme.onSurface else Color.White,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0x1FFFFFFF),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Read-Only SMS Policy: CHRONOS monitors SMS only to detect deadlines, exams, travel, and appointments. Outgoing SMS sending is permanently disabled.",
                        fontSize = 11.sp,
                        color = ThakkuColors.TextMuted,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
