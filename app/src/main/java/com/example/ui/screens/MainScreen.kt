package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.GpsStatus
import com.example.domain.GeoMath
import com.example.ui.MainUiState
import com.example.ui.theme.Azure500
import com.example.ui.theme.Azure600
import com.example.ui.theme.SignalAmber400
import com.example.ui.theme.SignalAmber600
import com.example.ui.theme.SignalCoral600
import com.example.ui.theme.SignalEmerald400
import com.example.ui.theme.SignalEmerald500
import com.example.ui.theme.SignalEmerald600

@Composable
fun MainScreen(
    uiState: MainUiState,
    onToggleTracking: () -> Unit,
    onManualRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestForegroundPermissions: () -> Unit,
    onRequestBackgroundPermission: () -> Unit,
    onConfirmBackgroundRationale: () -> Unit,
    onDismissBackgroundRationale: () -> Unit,
    onDismissFeedback: () -> Unit
) {
    val snapshot = uiState.snapshot
    val settings = uiState.settings
    val system = uiState.system
    val isTracking = snapshot.isTracking
    val scrollState = rememberScrollState()

    val isDark = isSystemInDarkTheme()
    val emeraldAccent = if (isDark) SignalEmerald400 else SignalEmerald600
    val amberAccent = if (isDark) SignalAmber400 else SignalAmber600

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // A. Header
                AppHeader(
                    isTracking = isTracking,
                    activeColor = emeraldAccent,
                    onOpenSettings = onOpenSettings
                )

                // Contextual alerts (GPS off, permissions, offline, API errors)
                StatusAlertsSection(
                    uiState = uiState,
                    amberAccent = amberAccent,
                    onOpenLocationSettings = onOpenLocationSettings,
                    onRequestForegroundPermissions = onRequestForegroundPermissions,
                    onRequestBackgroundPermission = onRequestBackgroundPermission,
                    onDismissFeedback = onDismissFeedback
                )

                // B. Hero City Display Card with live topographic radar rings
                HeroCityCard(
                    uiState = uiState,
                    activeColor = emeraldAccent,
                    amberAccent = amberAccent,
                    onManualRefresh = onManualRefresh
                )

                // C. Large Animated ON/OFF Tracking Control
                TrackingControlCard(
                    isTracking = isTracking,
                    isGpsReady = system.isGpsEnabled && system.hasLocationPermission,
                    activeColor = emeraldAccent,
                    onToggleTracking = onToggleTracking
                )

                // D. GPS Telemetry Grid (2x2)
                TelemetrySection(
                    uiState = uiState,
                    activeColor = emeraldAccent,
                    amberAccent = amberAccent
                )

                // Optional Coordinates Strip
                AnimatedVisibility(visible = settings.showCoordinates && snapshot.lastLatitude != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MyLocation,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Coordinates",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = GeoMath.formatCoordinates(
                                    snapshot.lastLatitude,
                                    snapshot.lastLongitude
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // E. Bottom Section — Battery Optimization & About/Privacy
                BottomInfoLinks(
                    isIgnoringBatteryOpt = system.isIgnoringBatteryOptimizations,
                    activeColor = emeraldAccent,
                    amberAccent = amberAccent,
                    onOpenBatterySettings = onOpenBatterySettings,
                    onOpenAbout = onOpenAbout
                )

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    if (uiState.showBackgroundRationaleDialog) {
        AlertDialog(
            onDismissRequest = onDismissBackgroundRationale,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
            },
            title = {
                Text(
                    text = "Allow Background Location",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = "Nearby City needs \"Allow all the time\" location access so it can keep identifying your nearest town and updating your home screen widget and persistent notification even when the app is closed or your screen is locked. Your coordinates are never uploaded to third-party servers.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmBackgroundRationale,
                    modifier = Modifier.testTag("confirm_bg_permission_button")
                ) {
                    Text("Open Permission")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissBackgroundRationale,
                    modifier = Modifier.testTag("dismiss_bg_permission_button")
                ) {
                    Text("Not Now")
                }
            }
        )
    }
}

@Composable
private fun AppHeader(
    isTracking: Boolean,
    activeColor: Color,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary,
                                Azure600
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = stringResource(R.string.cd_app_logo),
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column {
                Text(
                    text = "NEARBY CITY",
                    style = MaterialTheme.typography.titleLarge.copy(
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                if (isTracking) activeColor
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            )
                    )
                    Text(
                        text = if (isTracking) "Always-on tracker active" else "Standing by",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        IconButton(
            onClick = onOpenSettings,
            modifier = Modifier
                .size(48.dp)
                .testTag("settings_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = stringResource(R.string.cd_settings),
                tint = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

@Composable
private fun HeroCityCard(
    uiState: MainUiState,
    activeColor: Color,
    amberAccent: Color,
    onManualRefresh: () -> Unit
) {
    val snapshot = uiState.snapshot
    val city = snapshot.currentCity
    val isTracking = snapshot.isTracking
    val isOffline = snapshot.isOffline || city?.isOfflineFallback == true

    val infiniteTransition = rememberInfiniteTransition(label = "radarPulse")
    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseProgress"
    )

    val cardBorderColor by animateColorAsState(
        targetValue = when {
            isTracking && isOffline -> amberAccent.copy(alpha = 0.45f)
            isTracking -> activeColor.copy(alpha = 0.4f)
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(300),
        label = "heroBorder"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hero_city_card"),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        border = BorderStroke(1.2.dp, cardBorderColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surface,
                            MaterialTheme.colorScheme.secondary.copy(alpha = if (isTracking) 0.06f else 0.02f)
                        )
                    )
                )
        ) {
            // Subtle topographic radar rings behind the city readout
            val ringColor = if (isTracking) {
                if (isOffline) amberAccent else activeColor
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            Canvas(
                modifier = Modifier
                    .matchParentSize()
            ) {
                val center = Offset(size.width / 2f, size.height * 0.46f)
                val maxRadius = size.minDimension * 0.92f
                listOf(0.28f, 0.52f, 0.78f).forEach { factor ->
                    drawCircle(
                        color = ringColor.copy(alpha = if (isTracking) 0.07f else 0.035f),
                        radius = maxRadius * factor,
                        center = center,
                        style = Stroke(width = 1.5f)
                    )
                }
                if (isTracking) {
                    val animatedRadius = maxRadius * (0.2f + 0.78f * pulseProgress)
                    val alpha = (1f - pulseProgress) * 0.22f
                    drawCircle(
                        color = ringColor.copy(alpha = alpha),
                        radius = animatedRadius,
                        center = center,
                        style = Stroke(width = 2.5f)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Row: Label + Refresh action
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Radar,
                            contentDescription = null,
                            tint = if (isTracking) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "CURRENT NEAREST CITY",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = onManualRefresh,
                        enabled = !uiState.isRefreshing,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("manual_refresh_button")
                    ) {
                        if (uiState.isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.cd_refresh),
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Location pin badge
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isTracking && isOffline -> amberAccent.copy(alpha = 0.14f)
                                isTracking -> activeColor.copy(alpha = 0.14f)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = stringResource(R.string.cd_location_pin),
                        tint = when {
                            isTracking && isOffline -> amberAccent
                            isTracking -> activeColor
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // City Name readout — strictly real data or honest empty/loading state
                AnimatedContent(
                    targetState = city?.name to (isTracking to snapshot.gpsStatus),
                    transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
                    label = "cityNameTransition"
                ) { (name, statePair) ->
                    val (trackingNow, gpsNow) = statePair
                    val displayName = when {
                        !name.isNullOrBlank() -> name.uppercase()
                        trackingNow && gpsNow == GpsStatus.DISABLED -> "GPS DISABLED"
                        trackingNow -> "LOCATING..."
                        else -> "READY TO LOCATE"
                    }
                    Text(
                        text = displayName,
                        style = if (displayName.length > 14) {
                            MaterialTheme.typography.headlineSmall
                        } else {
                            MaterialTheme.typography.displayMedium
                        },
                        color = if (!name.isNullOrBlank()) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("detected_city_text")
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Subtitle with region / status
                val subtitle = when {
                    city != null && city.isOfflineFallback -> "Last known city · Offline mode"
                    city != null && city.adminArea.isNotBlank() -> buildString {
                        append(city.adminArea)
                        if (city.countryCode.isNotBlank()) {
                            append(", ")
                            append(city.countryCode)
                        }
                    }
                    city != null -> "Nearest recognized town/city"
                    isTracking && snapshot.gpsStatus == GpsStatus.DISABLED -> "Turn on GPS to detect your town"
                    isTracking -> "Searching nearby recognized settlements"
                    else -> "Turn on tracking to detect your nearest town"
                }

                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Pill metadata strip: distance + data source
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (city?.distanceMeters != null) {
                        StatusChip(
                            label = "${GeoMath.formatDistance(city.distanceMeters)} away",
                            tint = MaterialTheme.colorScheme.secondary,
                            container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.1f)
                        )
                    }
                    if (city != null) {
                        val chipTint = if (city.isOfflineFallback) amberAccent else activeColor
                        StatusChip(
                            label = if (city.isOfflineFallback) "Offline" else city.source.label,
                            tint = chipTint,
                            container = chipTint.copy(alpha = 0.12f)
                        )
                    } else if (!uiState.system.isMapsApiKeyConfigured) {
                        StatusChip(
                            label = "Device Geocoder",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            container = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(
    label: String,
    tint: Color,
    container: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = container
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun TrackingControlCard(
    isTracking: Boolean,
    isGpsReady: Boolean,
    activeColor: Color,
    onToggleTracking: () -> Unit
) {
    val containerColor by animateColorAsState(
        targetValue = if (isTracking) activeColor else MaterialTheme.colorScheme.primary,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "toggleCardBg"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (isTracking) 34.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "toggleThumbOffset"
    )
    val pulseScale = if (isTracking) {
        val t = rememberInfiniteTransition(label = "dotBlink")
        val s by t.animateFloat(
            initialValue = 0.85f,
            targetValue = 1.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotScale"
        )
        s
    } else {
        1f
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onToggleTracking)
            .testTag("tracking_toggle_button"),
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        shadowElevation = if (isTracking) 6.dp else 3.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = stringResource(R.string.cd_toggle_tracking),
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(
                                    if (isTracking) Color.White
                                    else Color.White.copy(alpha = 0.5f)
                                )
                        )
                        Text(
                            text = if (isTracking) "TRACKING ON" else "TRACKING OFF",
                            style = MaterialTheme.typography.titleLarge.copy(
                                letterSpacing = 0.8.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.White
                        )
                    }
                    Text(
                        text = when {
                            isTracking -> "Tap to stop background tracking"
                            !isGpsReady -> "Tap to grant access & start"
                            else -> "Tap to start always-on detection"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.86f)
                    )
                }
            }

            // Custom animated oversized switch visual
            Box(
                modifier = Modifier
                    .width(74.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.24f))
                    .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(50))
                    .padding(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .padding(start = thumbOffset)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isTracking) "ON" else "OFF",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = containerColor
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetrySection(
    uiState: MainUiState,
    activeColor: Color,
    amberAccent: Color
) {
    val snapshot = uiState.snapshot
    val system = uiState.system
    val gpsStatus = snapshot.gpsStatus

    val (gpsLabel, gpsTint, gpsIcon) = when {
        !system.hasLocationPermission -> Triple("No Access", SignalCoral600, Icons.Rounded.GpsOff)
        !system.isGpsEnabled -> Triple("Disabled", SignalCoral600, Icons.Rounded.GpsOff)
        gpsStatus == GpsStatus.ACTIVE -> Triple("Active", activeColor, Icons.Rounded.GpsFixed)
        gpsStatus == GpsStatus.LOW_ACCURACY -> Triple("Weak Signal", amberAccent, Icons.Rounded.GpsNotFixed)
        gpsStatus == GpsStatus.SEARCHING -> Triple("Searching", Azure500, Icons.Rounded.GpsNotFixed)
        else -> Triple("Standby", MaterialTheme.colorScheme.onSurfaceVariant, Icons.Rounded.GpsNotFixed)
    }

    val updatedTimestamp = when {
        snapshot.currentCity != null && snapshot.currentCity.timestampMillis > 0L ->
            GeoMath.formatTime(snapshot.currentCity.timestampMillis)
        snapshot.lastLocationUpdateMillis > 0L ->
            GeoMath.formatTime(snapshot.lastLocationUpdateMillis)
        else -> "—"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TelemetryCard(
                modifier = Modifier.weight(1f),
                icon = gpsIcon,
                iconTint = gpsTint,
                label = "GPS Signal",
                value = gpsLabel
            )
            TelemetryCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.MyLocation,
                iconTint = MaterialTheme.colorScheme.secondary,
                label = "Accuracy",
                value = GeoMath.formatAccuracy(snapshot.lastAccuracyMeters),
                isMonospace = true
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TelemetryCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Schedule,
                iconTint = MaterialTheme.colorScheme.secondary,
                label = "Last Updated",
                value = updatedTimestamp,
                isMonospace = true
            )
            TelemetryCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.PowerSettingsNew,
                iconTint = if (snapshot.isTracking) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "Tracking",
                value = if (snapshot.isTracking) "Active" else "Off"
            )
        }
    }
}

@Composable
private fun TelemetryCard(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String,
    isMonospace: Boolean = false
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = value,
                style = if (isMonospace) {
                    MaterialTheme.typography.titleMedium.copy(
                        fontFamily = com.example.ui.theme.JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                },
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StatusAlertsSection(
    uiState: MainUiState,
    amberAccent: Color,
    onOpenLocationSettings: () -> Unit,
    onRequestForegroundPermissions: () -> Unit,
    onRequestBackgroundPermission: () -> Unit,
    onDismissFeedback: () -> Unit
) {
    val system = uiState.system
    val snapshot = uiState.snapshot

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!system.hasLocationPermission) {
            AlertBanner(
                icon = Icons.Rounded.WarningAmber,
                title = "Location permission needed",
                body = "Grant location access so Nearby City can identify your closest town.",
                accent = SignalCoral600,
                actionLabel = "Grant",
                onAction = onRequestForegroundPermissions
            )
        } else if (!system.isGpsEnabled) {
            AlertBanner(
                icon = Icons.Rounded.GpsOff,
                title = "GPS is disabled",
                body = "Turn on device Location Services to resume automatic city updates.",
                accent = SignalCoral600,
                actionLabel = "Settings",
                onAction = onOpenLocationSettings
            )
        } else if (!system.hasBackgroundLocation) {
            AlertBanner(
                icon = Icons.Rounded.Shield,
                title = "Enable background tracking",
                body = "Allow location \"all the time\" for uninterrupted widget & notification updates.",
                accent = amberAccent,
                actionLabel = "Allow",
                onAction = onRequestBackgroundPermission
            )
        }

        if (!system.isOnline || snapshot.isOffline) {
            AlertBanner(
                icon = Icons.Rounded.CloudOff,
                title = "Offline mode",
                body = if (snapshot.currentCity != null) {
                    "Showing your last detected city until internet access returns."
                } else {
                    "GPS remains active, waiting for internet to identify your nearest city."
                },
                accent = amberAccent
            )
        }

        if (snapshot.apiError != null) {
            AlertBanner(
                icon = Icons.Rounded.WarningAmber,
                title = "Maps lookup notice",
                body = "${snapshot.apiError}. Falling back to device geocoder where available.",
                accent = amberAccent
            )
        }

        if (system.isBatterySaverOn && snapshot.isTracking) {
            AlertBanner(
                icon = Icons.Rounded.BatteryChargingFull,
                title = "Device Battery Saver is on",
                body = "Update intervals are relaxed automatically to preserve battery.",
                accent = amberAccent
            )
        }

        if (uiState.feedbackBanner != null) {
            AlertBanner(
                icon = Icons.Rounded.Info,
                title = uiState.feedbackBanner,
                body = null,
                accent = MaterialTheme.colorScheme.secondary,
                actionLabel = "OK",
                onAction = onDismissFeedback
            )
        }
    }
}

@Composable
private fun AlertBanner(
    icon: ImageVector,
    title: String,
    body: String?,
    accent: Color,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.1f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!body.isNullOrBlank()) {
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    colors = ButtonDefaults.textButtonColors(contentColor = accent)
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomInfoLinks(
    isIgnoringBatteryOpt: Boolean,
    activeColor: Color,
    amberAccent: Color,
    onOpenBatterySettings: () -> Unit,
    onOpenAbout: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenBatterySettings)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("battery_opt_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.BatteryChargingFull,
                    contentDescription = null,
                    tint = if (isIgnoringBatteryOpt) activeColor else amberAccent,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Battery Optimization",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isIgnoringBatteryOpt) {
                            "Unrestricted background execution enabled"
                        } else {
                            "Tap to prevent Android from pausing tracking"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAbout)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("about_privacy_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "About & Privacy Policy",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Detection engine, widget guide & privacy commitments",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
