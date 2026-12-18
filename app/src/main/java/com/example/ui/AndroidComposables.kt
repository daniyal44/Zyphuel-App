package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hide
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedButtonDefaults
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

object AndroidComposables {
    @JvmStatic
    @androidx.compose.runtime.Composable
    fun hideIcon() = Icons.Filled.Hide

    @JvmStatic
    @androidx.compose.runtime.Composable
    fun visibilityIcon() = Icons.Filled.Visibility
}

