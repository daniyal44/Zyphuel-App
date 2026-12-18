package com.example.ui

import androidx.compose.runtime.Composable
import java.io.File

@Composable
fun CrashRecoveryScreen(
    crashFile: File,
    retryInit: () -> Unit = {},
    crashMessage: String = "Crash"
) {
    androidx.compose.material3.Text("CrashRecoveryScreen stub")
}
