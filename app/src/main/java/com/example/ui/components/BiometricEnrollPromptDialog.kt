package com.example.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.example.security.AppModule

@Composable
fun BiometricEnrollPromptDialog(
    module: AppModule,
    onEnable: () -> Unit,
    onDecline: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDecline,
        title = { Text("Enable biometric login?") },
        text = { Text("Use fingerprint to sign in faster on this device.") },
        confirmButton = {
            TextButton(onClick = onEnable) {
                Text("Enable")
            }
        },
        dismissButton = {
            TextButton(onClick = onDecline) {
                Text("Not now")
            }
        }
    )
}
