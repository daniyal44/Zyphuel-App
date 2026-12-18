package com.example.ui

import androidx.compose.runtime.Composable
import com.example.ui.MainViewModel

@Composable
fun RiderCompleteProfileScreen(
    viewModel: MainViewModel,
    isRider: Boolean,
    onProfileComplete: () -> Unit = {}
) {
    androidx.compose.material3.Text("RiderCompleteProfileScreen stub")
}

@Composable
fun RiderCompleteProfileScreen(isRider: Boolean) {
    RiderCompleteProfileScreen(viewModel = MainViewModel(android.app.Application::class.java.cast(android.app.Activity::class.java.cast(null).application)), isRider = isRider)
}
