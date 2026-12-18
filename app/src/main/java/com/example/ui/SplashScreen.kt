package com.example.ui

import androidx.compose.runtime.Composable
import com.example.ui.MainViewModel

@Composable
fun SplashScreen(viewModel: MainViewModel = MainViewModel(android.app.Application::class.java.cast(android.app.Activity::class.java.cast(null).application))) {
    androidx.compose.material3.Text("SplashScreen stub")
}

@Composable
fun SplashScreen() {
    SplashScreen(MainViewModel(android.app.Application::class.java.cast(android.app.Activity::class.java.cast(null).application)))
}
