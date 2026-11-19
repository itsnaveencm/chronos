package com.thakku.assistant.ui.screens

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.data.local.MemoryEntity
import com.thakku.assistant.memory.MemoryBoundary
import com.thakku.assistant.memory.MemoryCategory
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun MemoryScreen(
    viewModel: ThakkuViewModel,
    modifier: Modifier = Modifier
) {
    val memories by viewModel.memories.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedBoundary by remember { mutableStateOf("All") }
    var showAddDialog by remember { mutableStateOf(false) }

    var newCategory by remember { mutableStateOf(MemoryCategory.ABOUT_ME) }
    var newBoundary by remember { mutableStateOf(MemoryBoundary.GLOBAL) }
    var newContent by remember { mutableStateOf("") }
    var newSource by remember { mutableStateOf("Manual Entry") }

    val categories = remember {
        listOf("All") + MemoryCategory.values().map { it.label }
    }

    val boundaries = remember {
        listOf("All", "GLOBAL", "WHATSAPP", "TELEGRAM_BOT", "TELEGRAM_USER", "LOCAL_ONLY")
    }

    val filteredMemories = remember(memories, searchQuery, selectedCategory, selectedBoundary) {
        memories.filter { mem ->
            val matchesCategory = selectedCategory == "All" || mem.category.equals(selectedCategory, ignoreCase = true)
            val matchesBoundary = selectedBoundary == "All" || mem.contextBoundary.equals(selectedBoundary, ignoreCase = true)
            val matchesQuery = searchQuery.isBlank() ||
                    mem.content.contains(searchQuery, ignoreCase = true) ||
                    mem.sourceContext.contains(searchQuery, ignoreCase = true)
            matchesCategory && matchesBoundary && matchesQuery
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = ThakkuColors.GlassSurfaceDark,
            titleContentColor = ThakkuColors.TextPrimary,
            textContentColor = ThakkuColors.TextSecondary,
            modifier = Modifier.border(1.dp, ThakkuColors.SpecularGlassBorderBrush, RoundedCornerShape(24.dp)),
            title = { Text("Add to Temporal Memory Vault", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Category:", fontSize = 11.sp, color = ThakkuColors.TextMuted)
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(MemoryCategory.values().toList()) { cat ->
                            val isSelected = newCategory == cat
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50.dp))
                                    .clickable { newCategory = cat }
                                    .background(if (isSelected) Color(0x33FFFFFF) else Color(0x1F17191D))
                                    .border(1.dp, if (isSelected) Color(0x4DFFFFFF) else Color(0x1AFFFFFF), RoundedCornerShape(50.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    cat.label,
                                    fontSize = 10.5.sp,
                                    color = if (isSelected) ThakkuColors.TextPrimary else ThakkuColors.TextMuted,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    Text("Context Boundary Isolation:", fontSize = 11.sp, color = ThakkuColors.TextMuted)
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(MemoryBoundary.values().toList()) { b ->
                            val isSelected = newBoundary == b
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50.dp))
                                    .clickable { newBoundary = b }
                                    .background(if (isSelected) Color(0x33FFFFFF) else Color(0x1F17191D))
                                    .border(1.dp, if (isSelected) Color(0x4DFFFFFF) else Color(0x1AFFFFFF), RoundedCornerShape(50.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    b.identifier,
                                    fontSize = 10.5.sp,
                                    color = if (isSelected) ThakkuColors.TextPrimary else ThakkuColors.TextMuted,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    GlassTextField(
                        value = newContent,
                        onValueChange = { newContent = it },
                        placeholder = "Memory Fact (e.g. Exam timetable starts Dec 15th)",
                        singleLine = false
                    )

                    GlassTextField(
                        value = newSource,
                        onValueChange = { newSource = it },
                        placeholder = "Source Context (e.g. User Profile or Syllabus)"
                    )
                }
            },
            confirmButton = {
                GlassButton(
                    onClick = {
                        if (newContent.isNotBlank()) {
                            viewModel.addHybridMemory(
                                category = newCategory.label,
                                content = newContent,
                                source = newSource,
                                boundary = newBoundary.identifier
                            )
                            showAddDialog = false
                            newContent = ""
                        }
                    },
                    isPrimary = true
                ) {
                    Text("Save Memory", color = ThakkuColors.TextPrimary)
                }
            },
            dismissButton = {
                GlassButton(
                    onClick = { showAddDialog = false },
                    isPrimary = false
                ) {
                    Text("Cancel", color = ThakkuColors.TextMuted)
                }
            }
        )
    }

    AtmosphericBackground(modifier = modifier) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                // Header
                Text(
                    text = "CHRONOS Memory Vault",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        color = ThakkuColors.TextPrimary
                    )
                )
                Text(
                    text = "Hybrid contextual memory bank with cryptographic boundary isolation.",
                    style = MaterialTheme.typography.bodySmall.copy(color = ThakkuColors.TextMuted)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Search Bar in Frosted Glass
                GlassTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Search memories or sources...",
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, tint = ThakkuColors.TextMuted)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear", tint = ThakkuColors.TextMuted)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("memory_search"),
                    shape = RoundedCornerShape(16.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Context Boundary Filter Row
                Text("Boundary Filter:", fontSize = 10.sp, color = ThakkuColors.TextMuted)
                Spacer(modifier = Modifier.height(4.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(boundaries) { b ->
                        val isSelected = selectedBoundary == b
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50.dp))
                                .clickable { selectedBoundary = b }
                                .background(if (isSelected) Color(0x33FFFFFF) else Color(0x1F17191D))
                                .border(1.dp, if (isSelected) Color(0x4DFFFFFF) else Color(0x1AFFFFFF), RoundedCornerShape(50.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = b,
                                fontSize = 10.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) ThakkuColors.TextPrimary else ThakkuColors.TextMuted
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Category Filter Chips
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(categories) { cat ->
                        val isSelected = selectedCategory == cat
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50.dp))
                                .clickable { selectedCategory = cat }
                                .background(if (isSelected) Color(0x33FFFFFF) else Color(0x1F17191D))
                                .border(1.dp, if (isSelected) Color(0x4DFFFFFF) else Color(0x1AFFFFFF), RoundedCornerShape(50.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = cat,
                                fontSize = 10.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) ThakkuColors.TextPrimary else ThakkuColors.TextMuted
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (filteredMemories.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Psychology,
                                contentDescription = null,
                                tint = ThakkuColors.TextMuted,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = if (searchQuery.isNotEmpty()) "No matching memories found" else "Memory vault is ready",
                                color = ThakkuColors.TextMuted,
                                fontSize = 13.sp
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredMemories, key = { it.id }) { memory ->
                            MemoryItemCard(
                                memory = memory,
                                onDelete = { viewModel.deleteMemory(memory.id) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Bottom Add Action Button
                GlassButton(
                    onClick = { showAddDialog = true },
                    isPrimary = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("add_memory_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = ThakkuColors.FrostedWhite)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Memory Fact", fontWeight = FontWeight.Bold, color = ThakkuColors.TextPrimary)
                }
            }
        }
    }
}

@Composable
fun MemoryItemCard(
    memory: MemoryEntity,
    onDelete: () -> Unit
) {
    val dateFormatter = remember { SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()) }

    GlassCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val boundaryColor = when (memory.contextBoundary) {
                        "GLOBAL" -> ThakkuColors.FrostedWhite
                        "WHATSAPP" -> ThakkuColors.SilverAccent
                        "TELEGRAM_BOT" -> ThakkuColors.SoftBlue
                        "TELEGRAM_USER" -> ThakkuColors.Amber
                        else -> ThakkuColors.TextMuted
                    }
                    GlassBadge(text = memory.contextBoundary, color = boundaryColor)
                    GlassBadge(text = memory.category, color = ThakkuColors.TextSecondary)
                    if (memory.isSensitive) {
                        GlassBadge(text = "SENSITIVE", color = ThakkuColors.CoralRed)
                    }
                }

                GlassIconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete Memory",
                        tint = ThakkuColors.TextMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = memory.content,
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp),
                color = ThakkuColors.TextPrimary,
                fontSize = 13.5.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Source: ${memory.sourceContext}" + if (memory.sourceId.isNotBlank()) " (${memory.sourceId})" else "",
                    style = MaterialTheme.typography.labelSmall.copy(color = ThakkuColors.TextMuted, fontSize = 10.sp)
                )
                Text(
                    text = dateFormatter.format(Date(memory.createdAt)),
                    style = MaterialTheme.typography.labelSmall.copy(color = ThakkuColors.TextMuted, fontSize = 10.sp)
                )
            }
        }
    }
}
