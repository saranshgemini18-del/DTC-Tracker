package com.dtc.radar

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dtc.radar.ui.RadarScreen
import com.dtc.radar.ui.RadarViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val radarViewModel: RadarViewModel = viewModel()
            RadarScreen(viewModel = radarViewModel)
        }
    }
}
