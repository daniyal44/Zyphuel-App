package com.example.ui

import androidx.compose.runtime.Composable
import com.example.ui.MainViewModel

@Composable
fun MarkDesiredLocationModal(
    onDismiss: () -> Unit,
    onSaveLocation: (String, String, Double, Double) -> Unit
) {
    androidx.compose.material3.Text("MarkDesiredLocationModal stub")
}
