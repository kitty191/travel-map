package com.tripmap.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tripmap.app.ui.MainScreen
import com.tripmap.app.ui.TripViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableHighRefreshRate()
        enableEdgeToEdge()
        setContent {
            val vm: TripViewModel = viewModel(factory = TripViewModel.Factory)
            val isDarkMap by remember(vm) {
                vm.uiState.map { it.isDarkMap }.distinctUntilChanged()
            }.collectAsState(initial = vm.uiState.value.isDarkMap)
            val view = LocalView.current

            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDarkMap
                controller.isAppearanceLightNavigationBars = !isDarkMap
                window.decorView.setBackgroundColor(
                    if (isDarkMap) 0xFF0B1322.toInt() else 0xFFEAF2F8.toInt()
                )
                window.isNavigationBarContrastEnforced = false
            }

            MaterialTheme(
                colorScheme = if (isDarkMap) {
                    darkColorScheme(
                        primary = Color(0xFF38BDF8),
                        secondary = Color(0xFF0EA5E9),
                        background = Color(0xFF0B1322),
                        surface = Color(0xFF0F172A)
                    )
                } else {
                    lightColorScheme(
                        primary = Color(0xFF2563EB),
                        secondary = Color(0xFF0EA5E9),
                        background = Color(0xFFEAF2F8),
                        surface = Color(0xFFF8FAFC)
                    )
                }
            ) {
                MainScreen(viewModel = vm)
            }
        }
    }

    private fun enableHighRefreshRate() {
        runCatching {
            val currentDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            } ?: return
            val currentMode = currentDisplay.mode
            val bestMode = currentDisplay.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
            if (bestMode != null && bestMode.modeId != currentMode.modeId) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = bestMode.modeId
                }
            }
        }
    }
}
