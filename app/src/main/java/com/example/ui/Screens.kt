package com.example.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.MainViewModel

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun AdminDashboardScreen(viewModel: MainViewModel) {
    val context = LocalContext.current

    TopAppBar(
        title = {
            Text(
                text = "Admin Dashboard",
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        },
        actions = {
            IconButton(
                onClick = {
                    // Show notifications
                    android.widget.Toast.makeText(
                        context,
                        "Notifications tapped",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                },
                modifier = Modifier.padding(end = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Notifications,
                    contentDescription = "Notifications",
                    tint = Color.White,
                    modifier = Modifier.padding(0.dp)
                )
            }
            IconButton(
                onClick = {
                    // Launch external URL
                    try {
                        @Suppress("DEPRECATION")
                        context.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://zyphuel.netlify.app")
                            )
                        )
                    } catch (_: Exception) {}
                },
                modifier = Modifier.padding(end = 8.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_new_version_download),
                    contentDescription = "New version download",
                    tint = Color.Red
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color(0xFF0F2B48)
        )
    )
}
