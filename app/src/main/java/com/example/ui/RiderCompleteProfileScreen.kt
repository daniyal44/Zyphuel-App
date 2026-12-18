package com.example.ui

import androidx.compose.runtime.Composable
import com.example.ui.MainViewModel

@Composable
fun RiderCompleteProfileScreen(
    viewModel: MainViewModel,
    isRider: Boolean = false,
    onProfileComplete: () -> Unit = {}
) {
    androidx.compose.material3.Text("RiderCompleteProfileScreen stub")
}
