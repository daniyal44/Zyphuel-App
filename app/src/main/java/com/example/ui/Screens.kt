package com.example.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import com.example.security.SmtpConfig
import androidx.compose.material3.Divider
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.util.DebugLogger
import com.example.ui.components.NotificationsDialog
import com.example.util.TermuxService
import com.example.data.OrderEntity
import com.example.viewmodel.MainViewModel

@Composable
fun AdminDashboardScreen(viewModel: MainViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val orders: List<com.example.data.OrderEntity> by viewModel.orders.collectAsState()
    val customers: List<com.example.data.UserEntity> by viewModel.customers.collectAsState()
    val riders: List<com.example.data.UserEntity> by viewModel.riders.collectAsState()
    val notifications by viewModel.notifications.collectAsState()
    val totalRevenue by viewModel.totalRevenue.collectAsState()
    val totalProfit by viewModel.totalProfit.collectAsState()
    val completedOrdersCount by viewModel.completedOrdersCount.collectAsState()
    val pendingOrdersCount by viewModel.pendingOrdersCount.collectAsState()
    val smtpConfig: com.example.security.SmtpConfig by viewModel.smtpConfig.collectAsState()
    val activeTab by viewModel.activeTab.collectAsState()

    var showNotificationsDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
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
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Notifications,
                            contentDescription = "Notifications",
                            tint = Color.White
                        )
                        if (notifications.isNotEmpty()) {
                            Badge(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 2.dp, end = 2.dp),
                                containerColor = Color.Red,
                                contentColor = Color.White
                            ) {
                                Text(
                                    text = "${notifications.size}",
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = {
                            // New version download button: mirror the website download action on Android.
                            TermuxService.launchUrl(
                                LocalContext.current,
                                "https://zyphuel.netlify.app"
                            )
                        },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(40.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_new_version_download),
                            contentDescription = "New version download",
                            tint = Color.Red,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0F2B48)
                )
            )
        }
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = viewModel.isRefreshing.value,
            onRefresh = { viewModel.refreshAll() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFF8FAFC))
                    .padding(innerPadding)
            ) {
                // KPI Cards
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    KpiCard(
                        title = "Total Revenue",
                        value = "Rs. ${totalRevenue.toInt()}",
                        subtitle = "from completed orders",
                        modifier = Modifier.weight(1f)
                    )
                    KpiCard(
                        title = "Total Profit",
                        value = "Rs. ${totalProfit.toInt()}",
                        subtitle = "delivery fees collected",
                        modifier = Modifier.weight(1f)
                    )
                }

                // Customer & Rider counts
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatCard(
                        title = "Customers",
                        value = "${customers.size}",
                        subtitle = "registered customers",
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        title = "Riders",
                        value = "${riders.size}",
                        subtitle = "active riders",
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        title = "Orders",
                        value = "${orders.size}",
                        subtitle = "total orders",
                        modifier = Modifier.weight(1f)
                    )
                }

                Divider(
                    color = Color(0xFFE2E8F0),
                    thickness = 1.dp,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                // SMTP Warning Card
                if (smtpConfig.appPassword.isEmpty() && smtpConfig.webhookUrl.isEmpty()) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFFEF2F2)
                        ),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFECACA)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = Color(0xFFDC2626),
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Email Gateway Inactive",
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF991B1B)
                                )
                                Text(
                                    text = "Configure Gmail SMTP to send real emails.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB91C1C)
                                )
                            }
                            IconButton(
                                onClick = { /* Navigate to settings */ }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Configure",
                                    tint = Color(0xFFDC2626)
                                )
                            }
                        }
                    }
                }

                // Orders List
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Recent Orders",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F2B48)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (orders.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No orders yet",
                                color = Color.Gray
                            )
                        }
                    } else {
                        orders.take(5).forEach { order ->
                            OrderRow(order = order)
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }

            // Notifications snackbar
            SnackbarHost(
                hostState = remember { SnackbarHostState() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp)
            )
        }
    }

    if (showNotificationsDialog) {
        // Notifications dialog is defined in the project; wire it once it exists.
    }
}

@Composable
private fun KpiCard(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        ),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F2B48)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray
            )
        }
    }
}

@Composable
private fun StatCard(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        ),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F2B48)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray
            )
        }
    }
}

@Composable
private fun OrderRow(order: OrderEntity) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        ),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = order.id.toString(),
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F2B48)
                )
                Text(
                    text = order.status,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray
                )
            }
            Text(
                text = "Rs. ${order.totalPrice.toInt()}",
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0284C7)
            )
        }
    }
}
