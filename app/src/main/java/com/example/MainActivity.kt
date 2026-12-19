package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.sdr.ui.SdrViewModel
import com.example.sdr.ui.SpectraSdrApp
import com.example.ui.theme.SpectraSdrTheme

class MainActivity : ComponentActivity() {
    private val sdrViewModel: SdrViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            sdrViewModel.handleUsbIntent(intent)
        }
        setContent {
            SpectraSdrTheme {
                SpectraSdrApp(viewModel = sdrViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sdrViewModel.handleUsbIntent(intent)
    }
}

