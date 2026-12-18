package com.example.ui

import androidx.compose.runtime.Composable
import com.example.ui.MainViewModel

@Composable
fun CustomerOrderHistoryScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit = {}
) {
    androidx.compose.material3.Text("CustomerOrderHistoryScreen stub")
}

@Composable
fun CustomerOrderHistoryScreen() {
    CustomerOrderHistoryScreen(viewModel = MainViewModel(android.app.Application::class.java.cast(android.app.Activity::class.java.cast(null).application)))
}
