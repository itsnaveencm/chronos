package com.thakku.assistant.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.data.local.ChatMessageEntity
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import kotlinx.coroutines.launch

@Composable
fun AssistantScreen(
    viewModel: ThakkuViewModel,
    onNavigateToApprovals: () -> Unit,
    onNavigateToTab: ((ThakkuTab) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val messages by viewModel.chatMessages.collectAsState()
    val isProcessing by viewModel.isProcessing.collectAsState()
    val thinkingStep by viewModel.thinkingStep.collectAsState()
    val mascotMood by viewModel.mascotMood.collectAsState()
    val isVoiceActive by viewModel.isVoiceActive.collectAsState()

    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    // Scroll to bottom when new messages arrive
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    // Mood Selector Dialog
    var showMoodDialog by remember { mutableStateOf(false) }

    if (showMoodDialog) {
        AlertDialog(
            onDismissRequest = { showMoodDialog = false },
            containerColor = ThakkuColors.GlassSurfaceDark,
            title = {
                Text(
                    text = "Chronos Companion Expression",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = ThakkuColors.TextPrimary
                    )
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Select emotional state or interact with Chronos to raise bonding score:",
                        fontSize = 12.sp,
                        color = ThakkuColors.TextMuted
                    )
                    MascotMood.values().take(11).forEach { mood ->
                        val isSelected = mood == mascotMood
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    viewModel.setMascotMood(mood)
                                    showMoodDialog = false
                                }
                                .background(if (isSelected) Color(0x33FFFFFF) else Color(0x1A17191D))
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) Color(0x59FFFFFF) else Color(0x14FFFFFF),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ThakkuMascot(mood = mood, modifier = Modifier.size(28.dp))
                            Text(
                                text = mood.name,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) Color.White else ThakkuColors.TextPrimary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                GlassButton(
                    onClick = { showMoodDialog = false },
                    isPrimary = true
                ) {
                    Text("Done", fontSize = 12.sp, color = ThakkuColors.TextPrimary)
                }
            }
        )
    }

    AtmosphericBackground(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {

            // 1. Frosted Mascot Hero Header
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(22.dp),
                backgroundColor = ThakkuColors.GlassCard
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp, horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .testTag("mascot_hero")
                            .clip(CircleShape)
                            .clickable { viewModel.petMascot() }
                    ) {
                        // Ambient radial glow behind mascot (Frosted white/silver illumination)
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            Color(0x2EFFFFFF),
                                            Color(0x0FFFFFFF),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                        ThakkuMascot(
                            mood = mascotMood,
                            modifier = Modifier.size(86.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Mood & Pet interaction pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x2B17191D))
                            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp))
                            .clickable { showMoodDialog = true }
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    when (mascotMood) {
                                        MascotMood.HAPPY, MascotMood.DONE, MascotMood.CELEBRATING -> ThakkuColors.SilverAccent
                                        MascotMood.LISTENING, MascotMood.EXCITED -> ThakkuColors.SoftBlue
                                        MascotMood.WORKING, MascotMood.THINKING -> ThakkuColors.Amber
                                        MascotMood.SAD -> ThakkuColors.CoralRed
                                        else -> Color.Gray
                                    }
                                )
                        )
                        Text(
                            text = "Mood: ${mascotMood.name} • Tap to Pet",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Medium,
                                color = ThakkuColors.TextSecondary,
                                fontSize = 11.sp
                            )
                        )
                    }

                    // Agent thinking progress chip
                    AnimatedVisibility(
                        visible = isProcessing && thinkingStep != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x33FFFFFF))
                                .border(1.dp, Color(0x59FFFFFF), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 2.dp,
                                color = ThakkuColors.SilverAccent
                            )
                            Text(
                                text = thinkingStep ?: "Thinking...",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = ThakkuColors.TextPrimary,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp
                                )
                            )
                        }
                    }
                }
            }

            // 2. MANDATORY HOME SCREEN FEATURE CAROUSEL (EXACTLY 3 CARDS VISIBLE AT ONCE)
            HomeScreenFeatureCarousel(
                onNavigateToTab = { tab ->
                    onNavigateToTab?.invoke(tab)
                },
                onNavigateToApprovals = onNavigateToApprovals
            )

            // 3. Quick Action Suggestion Chips in Frosted Glass
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val suggestions = listOf(
                    "💡 Flashlight" to "Toggle physical flashlight torch",
                    "📳 Haptic Pulse" to "Trigger custom haptic vibration pulse",
                    "🧹 Cache Clear" to "Clean storage cache and purge temporary files",
                    "📅 Study Plan" to "Create a 55-day milestone study plan with daily reminders",
                    "✅ Add Task" to "Add task Review Physics Milestone 1 syllabus",
                    "💬 WhatsApp Bot" to "Check WhatsApp contacts and toggle bot",
                    "🧠 Save Memory" to "Remember that my semester exam begins on Dec 15th"
                )
                items(suggestions) { (label, prompt) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50.dp))
                            .clickable {
                                inputText = prompt
                                viewModel.sendUserMessage(prompt)
                                inputText = ""
                            }
                            .background(Color(0x1F22262D))
                            .border(1.dp, Color(0x29FFFFFF), RoundedCornerShape(50.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            color = ThakkuColors.TextSecondary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // 4. Conversation History
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp, top = 4.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    ChatMessageItem(
                        message = msg,
                        onNavigateToApprovals = onNavigateToApprovals
                    )
                }
            }

            // 5. Voice Active Waveform Panel
            AnimatedVisibility(
                visible = isVoiceActive,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                GlassSurface(
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    backgroundColor = ThakkuColors.GlassSurfaceDark,
                    borderColor = Color(0x59FFFFFF),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            VoiceWaveform(modifier = Modifier.size(width = 44.dp, height = 22.dp))
                            Column {
                                Text(
                                    text = "Listening in Manglish...",
                                    color = ThakkuColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "Speak naturally with Chronos",
                                    color = ThakkuColors.TextMuted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                        GlassButton(
                            onClick = { viewModel.toggleVoiceInput() },
                            isPrimary = true,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Done", fontSize = 12.sp, color = ThakkuColors.TextPrimary)
                        }
                    }
                }
            }

            // 6. Frosted Message Input Dock
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                shape = RoundedCornerShape(26.dp),
                backgroundColor = ThakkuColors.GlassSurfaceDark,
                borderColor = Color(0x38FFFFFF)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Voice Mic Button
                    GlassIconButton(
                        onClick = { viewModel.toggleVoiceInput() },
                        isActive = isVoiceActive,
                        modifier = Modifier
                            .testTag("voice_button")
                            .size(38.dp)
                    ) {
                        Icon(
                            imageVector = if (isVoiceActive) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = "Voice Input",
                            tint = if (isVoiceActive) ThakkuColors.CoralRed else ThakkuColors.FrostedWhite,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Chat Input Field
                    GlassTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = "Ask Chronos in Malayalam or English...",
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_input"),
                        shape = RoundedCornerShape(20.dp)
                    )

                    // Send Button
                    val canSend = inputText.isNotBlank() && !isProcessing
                    GlassIconButton(
                        onClick = {
                            if (canSend) {
                                val textToSend = inputText
                                inputText = ""
                                viewModel.sendUserMessage(textToSend)
                            }
                        },
                        isActive = canSend,
                        modifier = Modifier
                            .testTag("send_button")
                            .size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Send,
                            contentDescription = "Send",
                            tint = if (canSend) ThakkuColors.FrostedWhite else ThakkuColors.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * MANDATORY FEATURE CAROUSEL:
 * - Exactly THREE feature cards visible simultaneously across the viewport.
 * - First 3 cards strictly: Chat, Tasks, Workspace.
 * - Followed by: Pet, Maps, Memory, Approvals.
 * - Snaps smoothly card by card with subtle indicator dots beneath.
 */
@Composable
fun HomeScreenFeatureCarousel(
    onNavigateToTab: (ThakkuTab) -> Unit,
    onNavigateToApprovals: () -> Unit,
    modifier: Modifier = Modifier
) {
    data class CarouselItem(
        val id: String,
        val title: String,
        val subtitle: String,
        val icon: ImageVector,
        val badge: String,
        val isPrimary: Boolean,
        val onClick: () -> Unit
    )

    val carouselItems = remember {
        listOf(
            // Item 1: Chat (Active Tab)
            CarouselItem(
                id = "carousel_chat",
                title = "Chat",
                subtitle = "Manglish AI",
                icon = Icons.Default.AutoAwesome,
                badge = "ACTIVE",
                isPrimary = true,
                onClick = { onNavigateToTab(ThakkuTab.ASSISTANT) }
            ),
            // Item 2: Tasks
            CarouselItem(
                id = "carousel_tasks",
                title = "Tasks",
                subtitle = "Schedule & Log",
                icon = Icons.Default.CheckCircle,
                badge = "SYSTEM",
                isPrimary = true,
                onClick = { onNavigateToTab(ThakkuTab.TASKS) }
            ),
            // Item 3: Workspace
            CarouselItem(
                id = "carousel_workspace",
                title = "Workspace",
                subtitle = "WhatsApp & Tools",
                icon = Icons.Default.Work,
                badge = "BRIDGE",
                isPrimary = true,
                onClick = { onNavigateToTab(ThakkuTab.WORKSPACE) }
            ),
            // Item 4: Pet Companion
            CarouselItem(
                id = "carousel_pet",
                title = "Pet Stage",
                subtitle = "Mood & Vitals",
                icon = Icons.Default.Pets,
                badge = "STAGE",
                isPrimary = false,
                onClick = { onNavigateToTab(ThakkuTab.PET) }
            ),
            // Item 5: Maps & Places
            CarouselItem(
                id = "carousel_maps",
                title = "Maps",
                subtitle = "Kerala Nav",
                icon = Icons.Default.Map,
                badge = "LOCAL",
                isPrimary = false,
                onClick = { onNavigateToTab(ThakkuTab.MAPS) }
            ),
            // Item 6: Approvals
            CarouselItem(
                id = "carousel_approvals",
                title = "Approvals",
                subtitle = "Risk Engine",
                icon = Icons.Default.Security,
                badge = "GUARD",
                isPrimary = false,
                onClick = onNavigateToApprovals
            )
        )
    }

    val carouselState = rememberLazyListState()
    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp

    // Calculate exact width so precisely THREE cards fit into the visible window
    val horizontalOuterPadding = 12.dp * 2
    val cardSpacing = 8.dp
    val cardWidth = (screenWidth - horizontalOuterPadding - (cardSpacing * 2)) / 3

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        // Horizontal snapping carousel showing exactly 3 cards
        LazyRow(
            state = carouselState,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_feature_carousel"),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(cardSpacing)
        ) {
            items(carouselItems, key = { it.id }) { item ->
                GlassCard(
                    modifier = Modifier
                        .width(cardWidth)
                        .height(98.dp)
                        .testTag(item.id),
                    isSelected = item.isPrimary,
                    onClick = item.onClick,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.Start
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (item.isPrimary) Color(0x40FFFFFF) else Color(0x2617191D))
                                        .border(
                                            1.dp,
                                            if (item.isPrimary) Color(0x66FFFFFF) else Color(0x26FFFFFF),
                                            RoundedCornerShape(8.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.title,
                                        tint = if (item.isPrimary) ThakkuColors.FrostedWhite else ThakkuColors.TextPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                Text(
                                    text = item.badge,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (item.isPrimary) ThakkuColors.FrostedWhite else ThakkuColors.TextMuted,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0x26FFFFFF))
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }

                            Column {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = ThakkuColors.TextPrimary,
                                        fontSize = 12.sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = ThakkuColors.TextMuted,
                                        fontSize = 9.sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Subtle carousel page indicator dots
        val activeIndex by remember {
            derivedStateOf {
                val layoutInfo = carouselState.layoutInfo
                val visible = layoutInfo.visibleItemsInfo
                if (visible.isNotEmpty()) visible.first().index else 0
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val totalDots = (carouselItems.size - 2).coerceAtLeast(1)
            repeat(totalDots) { dotIndex ->
                val isSelected = activeIndex == dotIndex
                Box(
                    modifier = Modifier
                        .padding(horizontal = 2.5.dp)
                        .size(width = if (isSelected) 14.dp else 4.dp, height = 3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isSelected) ThakkuColors.FrostedWhite else Color(0x2BFFFFFF))
                )
            }
        }
    }
}

/**
 * Frosted Glass Chat Bubble with distinct styling for User vs. Thakku companion.
 */
@Composable
fun ChatMessageItem(
    message: ChatMessageEntity,
    onNavigateToApprovals: () -> Unit
) {
    val isUser = message.sender == "user"

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isUser) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(0x3317191D))
                    .border(1.dp, Color(0x33FFFFFF), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                ThakkuMascot(
                    mood = MascotMood.HAPPY,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
        }

        Column(
            modifier = Modifier.widthIn(max = 290.dp),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
        ) {
            // Frosted Chat Surface
            val bubbleShape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            )

            val bubbleBg = if (isUser) {
                Color(0xCC292C31) // Smoky medium glass #292C31 for user bubble
            } else {
                ThakkuColors.GlassCard
            }

            val bubbleBorder = if (isUser) {
                Brush.linearGradient(listOf(Color(0x66FFFFFF), Color(0x26FFFFFF)))
            } else {
                ThakkuColors.SpecularGlassBorderBrush
            }

            Box(
                modifier = Modifier
                    .clip(bubbleShape)
                    .background(bubbleBg)
                    .border(1.dp, bubbleBorder, bubbleShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Column {
                    Text(
                        text = message.text,
                        color = ThakkuColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp, fontSize = 13.5.sp)
                    )

                    // Embedded Tool Call Frosted Card
                    if (message.toolCallName != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x2617191D))
                                .border(1.dp, Color(0x29FFFFFF), RoundedCornerShape(10.dp))
                                .padding(8.dp)
                        ) {
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Build,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = ThakkuColors.SilverAccent
                                    )
                                    Text(
                                        text = "Tool: ${message.toolCallName}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = ThakkuColors.FrostedWhite,
                                            fontSize = 11.sp
                                        )
                                    )
                                }
                                if (message.toolCallResult != null) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = message.toolCallResult,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                                        color = ThakkuColors.TextSecondary
                                    )
                                }

                                if (message.toolCallResult?.contains("Pending", ignoreCase = true) == true) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    GlassButton(
                                        onClick = onNavigateToApprovals,
                                        isPrimary = true,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Security,
                                            contentDescription = null,
                                            modifier = Modifier.size(12.dp),
                                            tint = ThakkuColors.FrostedWhite
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Review in Approvals", fontSize = 11.sp, color = ThakkuColors.TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Animated voice waveform with oscillating height bars in frosted white.
 */
@Composable
fun VoiceWaveform(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "waveform")
    val bar1 by infiniteTransition.animateFloat(
        initialValue = 0.3f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(400), repeatMode = RepeatMode.Reverse),
        label = "b1"
    )
    val bar2 by infiniteTransition.animateFloat(
        initialValue = 0.8f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(350), repeatMode = RepeatMode.Reverse),
        label = "b2"
    )
    val bar3 by infiniteTransition.animateFloat(
        initialValue = 0.2f, targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(500), repeatMode = RepeatMode.Reverse),
        label = "b3"
    )
    val bar4 by infiniteTransition.animateFloat(
        initialValue = 0.7f, targetValue = 0.4f,
        animationSpec = infiniteRepeatable(tween(450), repeatMode = RepeatMode.Reverse),
        label = "b4"
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        listOf(bar1, bar2, bar3, bar4).forEach { heightFraction ->
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight(heightFraction)
                    .clip(RoundedCornerShape(2.dp))
                    .background(ThakkuColors.FrostedWhite)
            )
        }
    }
}
