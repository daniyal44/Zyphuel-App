package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

object AndroidComposables {
    @Composable
    fun defaultModifier(): Modifier = Modifier

    @Composable
    fun defaultOutlinedButtonColors(
        containerColor: androidx.compose.ui.graphics.Color,
        contentColor: androidx.compose.ui.graphics.Color
    ): androidx.compose.material3.ButtonColors = ButtonDefaults.outlinedButtonColors(
        containerColor = containerColor,
        contentColor = contentColor
    )
}
