package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.core.AppContainer
import com.example.core.configureAppCheck
import com.example.ui.ForgeMeshApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before UI, ViewModels, or AI calls
        configureAppCheck(this, intent)

        // STEP 2: Enable edge-to-edge rendering
        enableEdgeToEdge()

        // STEP 3: Initialize manual DI container and Compose UI
        val container = AppContainer(applicationContext)
        setContent {
            ForgeMeshApp(container = container)
        }
    }
}
