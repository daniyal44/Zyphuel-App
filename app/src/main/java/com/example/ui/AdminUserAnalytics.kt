package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ButtonClickCount
import com.example.data.ServiceUsageCount
import com.example.data.SatisfactionDistribution
import com.example.data.UserSessionEntity
import com.example.util.DebugLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AdminUserAnalytics(viewModel: MainViewModel) {
    val customers by viewModel.allCustomers.collectAsState()
    val orders by viewModel.allOrders.collectAsState()

    var totalAppOpens by remember { mutableStateOf(0) }
    var mostClickedButtons by remember { mutableStateOf<List<ButtonClickCount>>(emptyList()) }
    var mostUsedServices by remember { mutableStateOf<List<ServiceUsageCount>>(emptyList()) }
    var avgSatisfaction by remember { mutableStateOf(0.0) }
    var satisfactionDistribution by remember { mutableStateOf<List<SatisfactionDistribution>>(emptyList()) }
    var totalSessions by remember { mutableStateOf(0) }
    var totalUsageHours by remember { mutableStateOf(0) }
    var recentSessions by remember { mutableStateOf<List<UserSessionEntity>>(emptyList()) }

    LaunchedEffect(Unit) {
        try {
                totalAppOpens = viewModel.repository.userEventDao.getTotalAppOpens()
                mostClickedButtons = viewModel.repository.userEventDao.getMostClickedButtons()
                mostUsedServices = viewModel.repository.userEventDao.getMostUsedServices()
                avgSatisfaction = viewModel.repository.userSatisfactionDao.getAverageSatisfaction() ?: 0.0
                satisfactionDistribution = viewModel.repository.userSatisfactionDao.getSatisfactionDistribution()
                val sessionsFlow = viewModel.repository.userSessionDao.getAllSessionsFlow()
                recentSessions = sessionsFlow.firstOrNull() ?: emptyList()
                totalSessions = recentSessions.size
                totalUsageHours = (recentSessions.sumOf { it.totalDurationSeconds } / 3600)
                DebugLogger.i("AdminUserAnalytics", "Analytics data loaded")
            } catch (e: Exception) {
                DebugLogger.w("AdminUserAnalytics", "Failed to load analytics: ${e.message}")
            }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF6750A4).copy(alpha = 0.05f))) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("User Analytics Dashboard", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = Color(0xFF6750A4)))
                Text("Detailed user behavior tracking: session duration, button clicks, service usage, app open/close times, and user satisfaction", style = MaterialTheme.typography.bodySmall.copy(color = Color.Gray))
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminStatCard(title = "Total App Opens", value = "$totalAppOpens", modifier = Modifier.weight(1f))
            AdminStatCard(title = "Total Sessions", value = "$totalSessions", modifier = Modifier.weight(1f))
            AdminStatCard(title = "Usage Hours", value = "$totalUsageHours", modifier = Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminStatCard(title = "Avg Satisfaction", value = "${String.format("%.1f", avgSatisfaction)}/5", modifier = Modifier.weight(1f))
            AdminStatCard(title = "Customers", value = "${customers.size}", modifier = Modifier.weight(1f))
            AdminStatCard(title = "Total Orders", value = "${orders.size}", modifier = Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Most Used Services", fontWeight = FontWeight.Bold, color = Color(0xFF6750A4))
                Spacer(modifier = Modifier.height(8.dp))
                if (mostUsedServices.isEmpty()) {
                    Text("No service usage data yet.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                } else {
                    mostUsedServices.sortedByDescending { it.count }.forEach { item ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(item.eventName, style = MaterialTheme.typography.bodyMedium)
                            Text("${item.count} uses", style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF6750A4), fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Most Clicked Buttons", fontWeight = FontWeight.Bold, color = Color(0xFF6750A4))
                Spacer(modifier = Modifier.height(8.dp))
                if (mostClickedButtons.isEmpty()) {
                    Text("No button click data yet.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                } else {
                    mostClickedButtons.sortedByDescending { it.count }.forEach { item ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(item.eventName, style = MaterialTheme.typography.bodyMedium)
                            Text("${item.count} clicks", style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF6750A4), fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("User Satisfaction Distribution", fontWeight = FontWeight.Bold, color = Color(0xFF6750A4))
                Spacer(modifier = Modifier.height(8.dp))
                if (satisfactionDistribution.isEmpty()) {
                    Text("No satisfaction data yet.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                } else {
                    satisfactionDistribution.sortedByDescending { it.satisfactionScore }.forEach { item ->
                        val stars = "⭐".repeat(item.satisfactionScore)
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("$stars (${item.satisfactionScore}/5)", style = MaterialTheme.typography.bodyMedium)
                            Text("${item.count} users", style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF6750A4), fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Recent User Sessions", fontWeight = FontWeight.Bold, color = Color(0xFF6750A4))
                Spacer(modifier = Modifier.height(8.dp))
                if (recentSessions.isEmpty()) {
                    Text("No session data yet.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                } else {
                    recentSessions.sortedByDescending { it.sessionStart }.take(10).forEach { session ->
                        val durationMin = session.totalDurationSeconds / 60
                        val durationSec = session.totalDurationSeconds % 60
                        Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC))) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(session.userName.ifBlank { session.userEmail }, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                    Text(session.role, style = MaterialTheme.typography.labelSmall.copy(color = Color.Gray))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Duration: ${durationMin}m ${durationSec}s", style = MaterialTheme.typography.bodySmall)
                                    Text("Opens: ${session.timesAppOpened}", style = MaterialTheme.typography.bodySmall)
                                }
                                Text("Started: ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(session.sessionStart))}", style = MaterialTheme.typography.labelSmall.copy(color = Color.Gray))
                                if (session.userSatisfied) {
                                    Text("User Satisfied", style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFF16A34A)))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}