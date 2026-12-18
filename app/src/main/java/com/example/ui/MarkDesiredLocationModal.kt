package com.example.ui

import androidx.compose.runtime.Composable
import com.example.ui.MainViewModel

@Composable
fun MarkDesiredLocationModal(
    viewModel: MainViewModel = MainViewModel(android.app.Application::class.java.cast(android.app.Activity::class.java.cast(null).application)),
    shopSelectEnabled: Boolean = false,
    shopSelectRequired: Boolean = false,
    onDismiss: () -> Unit = {},
    onSaveLocation: (String) -> Unit = {}
) {
    androidx.compose.material3.Text("MarkDesiredLocationModal stub")
}

@Composable
fun MarkDesiredLocationModal(shopSelectEnabled: Boolean, shopSelectRequired: Boolean) {
    MarkDesiredLocationModal(shopSelectEnabled = shopSelectEnabled, shopSelectRequired = shopSelectRequired)
}
