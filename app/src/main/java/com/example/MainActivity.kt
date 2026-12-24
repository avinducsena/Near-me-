package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.DarkThemeMode
import com.example.service.TrackingNotificationHelper
import com.example.ui.MainViewModel
import com.example.ui.screens.AboutPrivacyScreen
import com.example.ui.screens.MainScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.NearbyCityTheme
import com.example.util.PermissionHelper
import com.example.widget.NearbyCityWidgetProvider

private sealed interface AppDestination {
    data object Home : AppDestination
    data object Settings : AppDestination
    data object AboutPrivacy : AppDestination
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var pendingStartFromWidget = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (intent?.getBooleanExtra(NearbyCityWidgetProvider.EXTRA_REQUEST_START_TRACKING, false) == true) {
            pendingStartFromWidget.value = true
        }

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            var currentDestination by remember { mutableStateOf<AppDestination>(AppDestination.Home) }
            var pendingStartAfterPermission by remember { mutableStateOf(false) }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                viewModel.refreshSystemStatus()
                if (pendingStartAfterPermission) {
                    pendingStartAfterPermission = false
                    viewModel.startTracking()
                }
            }

            val locationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { results ->
                val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
                viewModel.refreshSystemStatus()
                if (granted) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        !PermissionHelper.hasNotificationPermission(this@MainActivity)
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else if (pendingStartAfterPermission) {
                        pendingStartAfterPermission = false
                        viewModel.startTracking()
                    }
                } else {
                    pendingStartAfterPermission = false
                    viewModel.setFeedback("Location permission was denied. Enable it in Settings to track your nearest city.")
                }
            }

            val backgroundPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                viewModel.refreshSystemStatus()
            }

            fun initiateStartWithPermissions() {
                if (!PermissionHelper.hasAnyLocationPermission(this@MainActivity)) {
                    pendingStartAfterPermission = true
                    locationPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                    return
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !PermissionHelper.hasNotificationPermission(this@MainActivity)
                ) {
                    pendingStartAfterPermission = true
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    return
                }
                viewModel.startTracking()
            }

            LaunchedEffect(pendingStartFromWidget.value) {
                if (pendingStartFromWidget.value) {
                    pendingStartFromWidget.value = false
                    initiateStartWithPermissions()
                }
            }

            val useDarkTheme = when (uiState.settings.darkThemeMode) {
                DarkThemeMode.SYSTEM -> isSystemInDarkTheme()
                DarkThemeMode.LIGHT -> false
                DarkThemeMode.DARK -> true
            }

            NearbyCityTheme(darkTheme = useDarkTheme) {
                AnimatedContent(
                    targetState = currentDestination,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "appNavigation"
                ) { destination ->
                    when (destination) {
                        AppDestination.Home -> {
                            MainScreen(
                                uiState = uiState,
                                onToggleTracking = {
                                    if (uiState.snapshot.isTracking) {
                                        viewModel.stopTracking()
                                    } else {
                                        initiateStartWithPermissions()
                                    }
                                },
                                onManualRefresh = {
                                    if (!PermissionHelper.hasAnyLocationPermission(this@MainActivity)) {
                                        locationPermissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    } else {
                                        viewModel.manualRefresh()
                                    }
                                },
                                onOpenSettings = { currentDestination = AppDestination.Settings },
                                onOpenAbout = { currentDestination = AppDestination.AboutPrivacy },
                                onOpenLocationSettings = {
                                    PermissionHelper.openLocationSettings(this@MainActivity)
                                },
                                onOpenBatterySettings = {
                                    PermissionHelper.openBatteryOptimizationSettings(this@MainActivity)
                                },
                                onRequestForegroundPermissions = {
                                    locationPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                },
                                onRequestBackgroundPermission = {
                                    viewModel.setShowBackgroundRationale(true)
                                },
                                onConfirmBackgroundRationale = {
                                    viewModel.setShowBackgroundRationale(false)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                        backgroundPermissionLauncher.launch(
                                            Manifest.permission.ACCESS_BACKGROUND_LOCATION
                                        )
                                    }
                                },
                                onDismissBackgroundRationale = {
                                    viewModel.setShowBackgroundRationale(false)
                                },
                                onDismissFeedback = { viewModel.dismissFeedbackBanner() }
                            )
                        }

                        AppDestination.Settings -> {
                            SettingsScreen(
                                uiState = uiState,
                                onBack = { currentDestination = AppDestination.Home },
                                onUpdateSettings = { transform -> viewModel.updateSettings(transform) },
                                onOpenNotificationSettings = {
                                    PermissionHelper.openNotificationChannelSettings(
                                        this@MainActivity,
                                        TrackingNotificationHelper.CHANNEL_ID_TRACKING
                                    )
                                },
                                onOpenBatterySettings = {
                                    PermissionHelper.openBatteryOptimizationSettings(this@MainActivity)
                                },
                                onClearSavedCity = { viewModel.clearSavedCity() }
                            )
                        }

                        AppDestination.AboutPrivacy -> {
                            AboutPrivacyScreen(
                                onBack = { currentDestination = AppDestination.Home }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(NearbyCityWidgetProvider.EXTRA_REQUEST_START_TRACKING, false)) {
            pendingStartFromWidget.value = true
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemStatus()
    }
}
