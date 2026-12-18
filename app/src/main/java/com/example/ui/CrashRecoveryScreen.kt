package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.util.DebugLogger

@Composable
fun CrashRecoveryScreen(
    error: Throwable? = null,
    onClearDataAndRetry: () -> Unit = {},
    onRetryWithoutClearing: () -> Unit = {}
) {
    DebugLogger.i("CrashRecoveryScreen", "Showing crash recovery screen")
    Surface(modifier = Modifier) {
        Column(
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(text = "App Crash Reported")
            Text(text = "Error: ${error?.message ?: "Unknown"}")
            androidx.compose.material3.Button(
                onClick = onRetryWithoutClearing
            ) {
                Text("Retry Without Clearing")
            }
            androidx.compose.material3.Button(
                onClick = onClearDataAndRetry
            ) {
                Text("Clear Data and Retry")
            }
        }
    }
}
