package com.thakku.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.agent.RiskLevel
import com.thakku.assistant.agent.ToolRegistry
import com.thakku.assistant.data.local.ApprovalEntity
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun ApprovalsScreen(
    viewModel: ThakkuViewModel,
    modifier: Modifier = Modifier
) {
    val pendingApprovals by viewModel.pendingApprovals.collectAsState()
    val allApprovals by viewModel.allApprovals.collectAsState()
    val resolvedApprovals = remember(allApprovals) { allApprovals.filter { it.decision != "pending" } }

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Pending, 1: History

    AtmosphericBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            // Vault Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0x33E26D68))
                        .border(1.dp, ThakkuColors.CoralRed, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = ThakkuColors.CoralRed,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column {
                    Text(
                        text = "Security Approvals",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = ThakkuColors.TextPrimary
                        )
                    )
                    Text(
                        text = "Human-in-the-loop safety gates for sensitive device actions",
                        style = MaterialTheme.typography.bodySmall.copy(color = ThakkuColors.TextMuted)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Frosted Tab Dock
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                backgroundColor = ThakkuColors.GlassSurfaceDark
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        0 to "Pending (${pendingApprovals.size})",
                        1 to "Audit History (${resolvedApprovals.size})"
                    ).forEach { (tabIdx, label) ->
                        val isSelected = selectedTab == tabIdx
                        val tabBg = if (isSelected) Color(0x33FFFFFF) else Color.Transparent
                        val tabBorder = if (isSelected) Color(0x4DFFFFFF) else Color.Transparent

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { selectedTab = tabIdx }
                                .background(tabBg)
                                .border(1.dp, tabBorder, RoundedCornerShape(16.dp))
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) ThakkuColors.TextPrimary else ThakkuColors.TextMuted
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (selectedTab == 0) {
                // Pending Approvals
                if (pendingApprovals.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircleOutline,
                                contentDescription = null,
                                tint = ThakkuColors.FrostedWhite,
                                modifier = Modifier.size(52.dp)
                            )
                            Text(
                                text = "All Clear • No Pending Approvals",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = ThakkuColors.TextPrimary
                            )
                            Text(
                                text = "CHRONOS will prompt you here whenever a high-consequence action is triggered.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ThakkuColors.TextMuted
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(pendingApprovals, key = { it.id }) { approval ->
                            ApprovalCard(
                                approval = approval,
                                onApprove = { viewModel.approveAction(approval) },
                                onReject = { viewModel.rejectAction(approval) }
                            )
                        }
                    }
                }
            } else {
                // Resolved History
                if (resolvedApprovals.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No resolved audit logs yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ThakkuColors.TextMuted
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(resolvedApprovals, key = { it.id }) { approval ->
                            ResolvedApprovalCard(approval = approval)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ApprovalCard(
    approval: ApprovalEntity,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    val toolDef = ToolRegistry.tools[approval.toolName]
    val riskLevel = toolDef?.riskLevel ?: RiskLevel.CONSEQUENCE_HIGH

    GlassCard(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header Row: Risk Badge & Tool Name
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (riskColor, riskLabel) = when (riskLevel) {
                    RiskLevel.CONSEQUENCE_HIGH -> Pair(ThakkuColors.CoralRed, "HIGH CONSEQUENCE")
                    RiskLevel.CONSEQUENCE_LOW -> Pair(ThakkuColors.Amber, "LOW CONSEQUENCE")
                    RiskLevel.READ_ONLY -> Pair(ThakkuColors.FrostedWhite, "READ ONLY")
                }

                GlassBadge(text = riskLabel, color = riskColor, icon = Icons.Default.WarningAmber)

                Text(
                    text = approval.toolName,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        color = ThakkuColors.TextMuted
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Action Title
            Text(
                text = approval.actionTitle,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = ThakkuColors.TextPrimary
                )
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Consequence
            Text(
                text = approval.consequence,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = ThakkuColors.TextSecondary,
                    lineHeight = 20.sp
                )
            )

            if (!approval.permission.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = ThakkuColors.TextMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Permission: ${approval.permission}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = ThakkuColors.TextMuted
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Payload Box in Frosted Dark
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x1F000000))
                    .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(10.dp))
                    .padding(10.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "PAYLOAD JSON",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = ThakkuColors.TextMuted
                            )
                        )
                        Text(
                            text = "HASH: ${approval.payloadHash}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = ThakkuColors.FrostedWhite
                            )
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = approval.payloadJson,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = ThakkuColors.TextPrimary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassButton(
                    onClick = onReject,
                    isPrimary = false,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("reject_approval_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp), tint = ThakkuColors.CoralRed)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reject", color = ThakkuColors.CoralRed, fontWeight = FontWeight.Bold)
                }

                GlassButton(
                    onClick = onApprove,
                    isPrimary = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("approve_approval_button")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp), tint = ThakkuColors.TextPrimary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Approve", color = ThakkuColors.TextPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun ResolvedApprovalCard(approval: ApprovalEntity) {
    val isApproved = approval.decision == "approved"
    val dateFormatter = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }

    GlassCard(
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .padding(14.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = approval.actionTitle,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = ThakkuColors.TextPrimary
                    )
                )
                Text(
                    text = "Tool: ${approval.toolName} • ${dateFormatter.format(Date(approval.timestamp))}",
                    style = MaterialTheme.typography.labelSmall.copy(color = ThakkuColors.TextMuted)
                )
            }

            GlassBadge(
                text = if (isApproved) "APPROVED" else "REJECTED",
                color = if (isApproved) ThakkuColors.FrostedWhite else ThakkuColors.CoralRed
            )
        }
    }
}
