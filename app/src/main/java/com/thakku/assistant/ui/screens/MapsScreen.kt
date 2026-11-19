package com.thakku.assistant.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.maps.MapPlace
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel

@Composable
fun MapsScreen(
    viewModel: ThakkuViewModel,
    modifier: Modifier = Modifier
) {
    val maps = viewModel.mapsManager
    val selectedCategory by maps.selectedCategory.collectAsState()
    val selectedPlace by maps.selectedPlace.collectAsState()
    val activeRoute by maps.activeRoute.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    val categories = listOf("All", "Cafes", "Parks", "EV Stations", "Food", "Hospitals")

    val filteredPlaces = remember(selectedCategory, searchQuery) {
        maps.samplePlaces.filter { place ->
            val matchCat = selectedCategory == "All" || place.category == selectedCategory
            val matchQuery = searchQuery.isBlank() ||
                    place.name.contains(searchQuery, ignoreCase = true) ||
                    place.address.contains(searchQuery, ignoreCase = true)
            matchCat && matchQuery
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ThakkuColors.DeepBlack)
    ) {
        // Search & Filter Header in Frosted Glass
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
            backgroundColor = ThakkuColors.GlassSurfaceDark
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                GlassTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Search places, EV stations, cafes in Kerala...",
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = ThakkuColors.TextMuted) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear", tint = ThakkuColors.TextMuted)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        val isSelected = selectedCategory == cat
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50.dp))
                                .clickable { maps.selectCategory(cat) }
                                .background(if (isSelected) Color(0x33FFFFFF) else Color(0x1F17191D))
                                .border(1.dp, if (isSelected) Color(0x4DFFFFFF) else Color(0x1AFFFFFF), RoundedCornerShape(50.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = cat,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) ThakkuColors.TextPrimary else ThakkuColors.TextMuted
                            )
                        }
                    }
                }
            }
        }

        // Dark Atmospheric Map Canvas Area
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.1f)
                .background(Color(0xFF020304))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Monochrome dark map palette
                val roadColor = Color(0x33292C31)
                val parkGrey = Color(0x2422262D)
                val waterGrey = Color(0x2B1A222C)

                // Park polygon
                drawRoundRect(
                    color = parkGrey,
                    topLeft = Offset(w * 0.1f, h * 0.15f),
                    size = Size(w * 0.35f, h * 0.35f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(16f, 16f)
                )

                // River bend
                val riverPath = Path().apply {
                    moveTo(w * 0.7f, 0f)
                    cubicTo(w * 0.65f, h * 0.4f, w * 0.85f, h * 0.6f, w * 0.75f, h)
                }
                drawPath(riverPath, waterGrey, style = Stroke(width = 30f))

                // Roads network
                drawLine(roadColor, Offset(0f, h * 0.35f), Offset(w, h * 0.35f), strokeWidth = 24f)
                drawLine(roadColor, Offset(0f, h * 0.70f), Offset(w, h * 0.70f), strokeWidth = 20f)
                drawLine(roadColor, Offset(w * 0.45f, 0f), Offset(w * 0.45f, h), strokeWidth = 22f)
                drawLine(roadColor, Offset(w * 0.20f, 0f), Offset(w * 0.20f, h), strokeWidth = 16f)

                // Navigation Route Polyline if active
                if (activeRoute != null) {
                    val routePath = Path().apply {
                        moveTo(w * 0.45f, h * 0.70f)
                        lineTo(w * 0.45f, h * 0.35f)
                        lineTo(w * 0.20f, h * 0.35f)
                        lineTo(w * 0.20f, h * 0.25f)
                    }
                    drawPath(routePath, ThakkuColors.FrostedWhite, style = Stroke(width = 10f))
                }

                // User Location Pulsing Dot
                drawCircle(Color(0xFF2979FF).copy(alpha = 0.3f), radius = 24f, center = Offset(w * 0.45f, h * 0.70f))
                drawCircle(Color.White, radius = 9f, center = Offset(w * 0.45f, h * 0.70f))
                drawCircle(Color(0xFF2979FF), radius = 6f, center = Offset(w * 0.45f, h * 0.70f))
            }

            // Interactive Frosted Map Pins
            filteredPlaces.forEachIndexed { index, place ->
                val offsetX = when (index % 4) {
                    0 -> 0.20f
                    1 -> 0.45f
                    2 -> 0.72f
                    else -> 0.30f
                }
                val offsetY = when (index % 4) {
                    0 -> 0.25f
                    1 -> 0.35f
                    2 -> 0.50f
                    else -> 0.65f
                }

                val isSelected = selectedPlace?.id == place.id

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = (offsetX * 280).dp, top = (offsetY * 260).dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { maps.selectPlace(place) }
                            .background(if (isSelected) Color(0xD9292C31) else Color(0xCC17191D))
                            .border(
                                width = 1.dp,
                                color = if (isSelected) Color(0x66FFFFFF) else Color(0x33FFFFFF),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = when (place.category) {
                                    "Cafes" -> Icons.Default.LocalCafe
                                    "Parks" -> Icons.Default.Park
                                    "EV Stations" -> Icons.Default.EvStation
                                    "Food" -> Icons.Default.Restaurant
                                    else -> Icons.Default.LocalHospital
                                },
                                contentDescription = null,
                                tint = if (isSelected) ThakkuColors.FrostedWhite else ThakkuColors.TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = place.name.take(12),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) ThakkuColors.TextPrimary else ThakkuColors.TextSecondary
                            )
                        }
                    }
                }
            }

            // Locate Me Glass FAB
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                GlassIconButton(
                    onClick = {
                        maps.selectPlace(maps.samplePlaces.first())
                    },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = "Locate Me", tint = ThakkuColors.FrostedWhite)
                }
            }
        }

        // Bottom Details & Turn-by-Turn Routing Panel in Frosted Glass
        GlassSurface(
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            backgroundColor = ThakkuColors.GlassSurfaceDark,
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.9f)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                if (activeRoute != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Navigation to ${activeRoute?.destinationName}",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = ThakkuColors.TextPrimary
                                )
                            )
                            Text(
                                text = "🚗 ${activeRoute?.driveDuration} • 🚶 ${activeRoute?.walkDuration} (${activeRoute?.totalDistance})",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = ThakkuColors.FrostedWhite,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                        GlassIconButton(
                            onClick = { maps.clearRoute() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close Route", tint = ThakkuColors.TextMuted, modifier = Modifier.size(16.dp))
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(activeRoute!!.steps) { step ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (step.iconName == "turn_right") Icons.Default.TurnRight else Icons.Default.Straight,
                                    contentDescription = null,
                                    tint = ThakkuColors.FrostedWhite,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(step.instruction, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ThakkuColors.TextPrimary)
                                    Text(step.distance, fontSize = 10.sp, color = ThakkuColors.TextMuted)
                                }
                            }
                        }
                    }
                } else if (selectedPlace != null) {
                    val place = selectedPlace!!
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                place.name,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = ThakkuColors.TextPrimary
                                )
                            )
                            Text(place.address, style = MaterialTheme.typography.bodySmall.copy(color = ThakkuColors.TextMuted))
                            Text("⭐ ${place.rating} • ${place.distance} away", fontSize = 11.sp, color = ThakkuColors.Amber)
                        }

                        GlassButton(
                            onClick = { maps.selectPlace(place) },
                            isPrimary = true,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Directions, contentDescription = null, modifier = Modifier.size(15.dp), tint = ThakkuColors.TextPrimary)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Route", fontSize = 12.sp, color = ThakkuColors.TextPrimary)
                        }
                    }
                } else {
                    Text(
                        "Select any place on the map to preview route and travel times.",
                        color = ThakkuColors.TextMuted,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}
