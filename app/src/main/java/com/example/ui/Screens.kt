package com.example.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.ExperimentalMaterial3Api
import com.example.R
import com.example.util.TermuxService
import com.example.viewmodel.MainViewModel
import com.example.data.NotificationEntity

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun AdminDashboardScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val notifications: List<NotificationEntity> by viewModel.notifications.collectAsState()
    var showNotificationsDialog by remember { mutableStateOf(false) }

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
                onClick = { showNotificationsDialog = true },
                modifier = Modifier.padding(end = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Notifications,
                    contentDescription = "Notifications",
                    tint = Color.White
                )
                if (notifications.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(top = 2.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Badge(
                            containerColor = Color.Red,
                            contentColor = Color.White
                        ) {
                            Text(
                                text = notifications.size.toString(),
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
            IconButton(
                onClick = {
                    TermuxService.launchUrl(
                        LocalContext.current,
                        "https://zyphuel.netlify.app"
                    )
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
