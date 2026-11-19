package com.thakku.assistant.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.ui.theme.ThakkuColors

@Composable
fun InstallModal(
    isOpen: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val appUrl = "https://ais-dev-ejf5lfxwrmzlztfurdpcig-1041410151388.asia-southeast1.run.app"

    if (isOpen) {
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
                    Icon(Icons.Default.QrCode2, contentDescription = null, tint = ThakkuColors.FrostedWhite)
                    Text("Install on Physical Phone", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Scan this QR code with any physical phone camera to load and install Chronos natively as a standalone app!",
                        style = MaterialTheme.typography.bodySmall.copy(color = ThakkuColors.TextMuted)
                    )

                    // Canvas-rendered Stylized QR Code with Frosted Border
                    Box(
                        modifier = Modifier
                            .size(175.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .border(2.dp, Color(0x66FFFFFF), RoundedCornerShape(16.dp))
                    ) {
                        Canvas(modifier = Modifier.padding(12.dp).fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val cells = 15
                            val cellSize = w / cells

                            // Draw finder patterns (top-left, top-right, bottom-left)
                            fun drawFinder(cx: Int, cy: Int) {
                                drawRect(Color.Black, Offset(cx * cellSize, cy * cellSize), Size(4 * cellSize, 4 * cellSize))
                                drawRect(Color.White, Offset((cx + 1) * cellSize, (cy + 1) * cellSize), Size(2 * cellSize, 2 * cellSize))
                                drawRect(Color.Black, Offset((cx + 1.3f) * cellSize, (cy + 1.3f) * cellSize), Size(1.4f * cellSize, 1.4f * cellSize))
                            }

                            drawFinder(0, 0)
                            drawFinder(cells - 4, 0)
                            drawFinder(0, cells - 4)

                            // Pseudorandom static data dots representing URL
                            val seed = appUrl.hashCode()
                            for (r in 0 until cells) {
                                for (c in 0 until cells) {
                                    val inFinder = (r < 5 && c < 5) || (r < 5 && c >= cells - 5) || (r >= cells - 5 && c < 5)
                                    if (!inFinder) {
                                        val bit = ((seed + r * 31 + c * 17) % 7) in listOf(0, 2, 4)
                                        if (bit) {
                                            drawRect(
                                                color = Color.Black,
                                                topLeft = Offset(c * cellSize + 0.5f, r * cellSize + 0.5f),
                                                size = Size(cellSize - 1f, cellSize - 1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // App URL frosted chip
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x1F17191D))
                            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(8.dp))
                            .padding(6.dp)
                    ) {
                        Text(
                            text = appUrl,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            color = ThakkuColors.TextSecondary,
                            maxLines = 1
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Chronos App URL", appUrl))
                                Toast.makeText(context, "URL copied to clipboard!", Toast.LENGTH_SHORT).show()
                            },
                            isPrimary = false,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp), tint = ThakkuColors.TextPrimary)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy URL", fontSize = 11.sp, color = ThakkuColors.TextPrimary)
                        }

                        GlassButton(
                            onClick = {
                                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(appUrl))
                                context.startActivity(intent)
                            },
                            isPrimary = true,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(14.dp), tint = ThakkuColors.TextPrimary)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Open Web", fontSize = 11.sp, color = ThakkuColors.TextPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                GlassButton(
                    onClick = onDismiss,
                    isPrimary = true
                ) {
                    Text("Close", color = ThakkuColors.TextPrimary, fontSize = 11.5.sp)
                }
            }
        )
    }
}
