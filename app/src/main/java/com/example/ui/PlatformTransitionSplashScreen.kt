package com.example.ui

import androidx.compose.runtime.Composable
import com.example.ui.MainViewModel

@Composable
fun PlatformTransitionSplashScreen(
    viewModel: MainViewModel = MainViewModel(android.app.Application::class.java.cast(android.app.Activity::class.java.cast(null).application)),
    targetPlatformName: String = "platform"
) {
    androidx.compose.material3.Text("PlatformTransitionSplashScreen stub")
}

@Composable
fun PlatformTransitionSplashScreen() {
    PlatformTransitionSplashScreen()
}
