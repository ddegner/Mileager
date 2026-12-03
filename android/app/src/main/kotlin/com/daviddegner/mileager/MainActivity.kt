package com.daviddegner.mileager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.daviddegner.mileager.ui.MileagerApp
import com.daviddegner.mileager.ui.theme.MileagerTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MileagerTheme {
                MileagerApp()
            }
        }
    }
}
