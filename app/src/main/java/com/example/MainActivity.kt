package com.example

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.screens.AlignmentScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.PanelConfigScreen
import com.example.ui.theme.*

enum class SolarScreen(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DASHBOARD("Dashboard", Icons.Filled.WbSunny, Icons.Outlined.WbSunny),
    ALIGNMENT("Alignment", Icons.Filled.Explore, Icons.Outlined.Explore),
    CONFIG("Panel Setup", Icons.Filled.Tune, Icons.Outlined.Tune)
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            SolarSenseTheme {
                val viewModel: MainViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                var currentScreen by rememberSaveable { mutableStateOf(SolarScreen.DASHBOARD) }

                // Automatic Location Permission Request on App Launch
                val locationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { permissions ->
                    val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
                    val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
                    if (fineGranted || coarseGranted) {
                        viewModel.startLocationUpdates()
                    }
                }

                LaunchedEffect(Unit) {
                    locationPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }

                // Lifecycle sensor awareness
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> viewModel.startSensors()
                            Lifecycle.Event.ON_STOP -> {
                                if (!isChangingConfigurations) {
                                    viewModel.stopRecording()
                                }
                                viewModel.stopSensors()
                            }
                            else -> {}
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                // Handle system back navigation to return to Dashboard
                BackHandler(enabled = currentScreen != SolarScreen.DASHBOARD) {
                    currentScreen = SolarScreen.DASHBOARD
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = SolarWhite,
                    bottomBar = {
                        SolarNavigationBar(
                            currentScreen = currentScreen,
                            onSelectScreen = { currentScreen = it }
                        )
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (currentScreen) {
                            SolarScreen.DASHBOARD -> DashboardScreen(
                                viewModel = viewModel,
                                uiState = uiState,
                                onNavigateToAlignment = { currentScreen = SolarScreen.ALIGNMENT }
                            )
                            SolarScreen.ALIGNMENT -> AlignmentScreen(
                                viewModel = viewModel,
                                uiState = uiState
                            )
                            SolarScreen.CONFIG -> PanelConfigScreen(
                                viewModel = viewModel,
                                uiState = uiState
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SolarNavigationBar(
    currentScreen: SolarScreen,
    onSelectScreen: (SolarScreen) -> Unit,
    modifier: Modifier = Modifier
) {
    NavigationBar(
        modifier = modifier
            .border(width = 1.dp, color = SolarCardBorder)
            .testTag("solar_bottom_navigation"),
        containerColor = SolarWhite,
        tonalElevation = 2.dp,
        windowInsets = WindowInsets.navigationBars
    ) {
        SolarScreen.entries.forEach { screen ->
            val isSelected = currentScreen == screen
            NavigationBarItem(
                selected = isSelected,
                onClick = { onSelectScreen(screen) },
                icon = {
                    Icon(
                        imageVector = if (isSelected) screen.selectedIcon else screen.unselectedIcon,
                        contentDescription = screen.title,
                        modifier = Modifier.size(24.dp)
                    )
                },
                label = {
                    Text(
                        text = screen.title,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = SolarOnyx,
                    selectedTextColor = SolarOnyx,
                    indicatorColor = SolarWarmCream,
                    unselectedIconColor = SolarCharcoal,
                    unselectedTextColor = SolarCharcoal
                ),
                modifier = Modifier.testTag("nav_${screen.name.lowercase()}")
            )
        }
    }
}
