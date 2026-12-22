package com.tripmap.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tripmap.app.ui.MainScreen
import com.tripmap.app.ui.TripViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: TripViewModel = viewModel(factory = TripViewModel.Factory)
            val state by vm.uiState.collectAsState()
            val view = LocalView.current

            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !state.isDarkMap
                controller.isAppearanceLightNavigationBars = !state.isDarkMap
            }

            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF2563EB),
                    secondary = Color(0xFF0EA5E9),
                    background = Color(0xFFEAF2F8),
                    surface = Color(0xFFF8FAFC)
                )
            ) {
                MainScreen(viewModel = vm)
            }
        }
    }
}
