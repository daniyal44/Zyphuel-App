package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.BuildConfig
import com.example.security.AppModule
import com.example.security.BiometricSecurityManager
import com.example.security.SecureStorageManager

private val BgColor = Color(0xFF111827)
private val CardColor = Color(0xFF1F2937)
private val CyanAccent = Color(0xFF38BDF8)
private val TealAccent = Color(0xFF06B6D4)
private val GreenBadge = Color(0xFF22C55E)
private val GreenBadgeBg = Color(0xFF14532D)
private val RedColor = Color(0xFFEF4444)
private val MutedGray = Color(0xFF9CA3AF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuritySettingsScreen(
    viewModel: MainViewModel,
    module: AppModule,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity

    val currentUser by viewModel.currentUser.collectAsState()

    val isCustomerBioEnabled by viewModel.isCustomerBioEnabled.collectAsState()
    val isRiderBioEnabled by viewModel.isRiderBioEnabled.collectAsState()
    val isAdminBioEnabled by viewModel.isAdminBioEnabled.collectAsState()

    val isBioEnabled = when (module) {
        AppModule.CUSTOMER -> isCustomerBioEnabled
        AppModule.RIDER -> isRiderBioEnabled
        AppModule.ADMIN -> isAdminBioEnabled
    }

    var showPromptDialog by remember { mutableStateOf(false) }

    // Biometric preference toggles
    var verifyForOrders by remember { mutableStateOf(isBioEnabled) }
    var quickAppLaunchLock by remember { mutableStateOf(isBioEnabled) }

    LaunchedEffect(Unit) {
        viewModel.refreshSecurityAndBiometricStates(context)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Security & Biometrics",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Text(
                            text = "Manage app protection and biometric access",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedGray
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("security_settings_back_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = CyanAccent
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgColor)
            )
        },
        containerColor = BgColor
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Hero Card: Biometric Authentication Banner
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CardColor),
                border = BorderStroke(1.dp, TealAccent.copy(alpha = 0.3f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Fingerprint + Face icon
                    Surface(
                        shape = CircleShape,
                        color = CardColor,
                        modifier = Modifier.size(72.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Fingerprint,
                                contentDescription = null,
                                tint = TealAccent,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }
                    Text(
                        text = "Biometric Authentication",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Use Fingerprint or Face ID for secure, instant access",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedGray,
                        textAlign = TextAlign.Center
                    )
                    // Status Badge
                    Surface(
                        shape = RoundedCornerShape(50.dp),
                        color = GreenBadgeBg
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = GreenBadge,
                                modifier = Modifier.size(18.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            Text(
                                text = "STATUS: ENABLED",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = GreenBadge
                            )
                        }
                    }
                }
            }

            // Section: BIOMETRIC PREFERENCES
            Text(
                text = "BIOMETRIC PREFERENCES",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                ),
                color = MutedGray
            )

            // Toggle Item 1: Enable Biometric Login
            SecurityToggleItem(
                icon = Icons.Filled.Fingerprint,
                title = "Enable Biometric Login",
                subtitle = "Unlock app with Fingerprint / Face ID",
                checked = isBioEnabled,
                onCheckedChange = { newValue ->
                    if (newValue) {
                        if (currentUser == null) {
                            Toast.makeText(context, "Please log in first to enable biometrics.", Toast.LENGTH_SHORT).show()
                            return@SecurityToggleItem
                        }
                        if (activity != null) {
                            BiometricSecurityManager.showBiometricPrompt(
                                activity = activity,
                                title = "Enable Biometric Login",
                                subtitle = "Scan your fingerprint on your Android device",
                                description = "Account: ${currentUser?.email}",
                                onSuccess = {
                                    viewModel.enableBiometricForModule(context, module, currentUser!!)
                                    Toast.makeText(context, "Biometric authentication enabled successfully! 👆", Toast.LENGTH_SHORT).show()
                                },
                                onError = { code, err ->
                                    Toast.makeText(context, err.toString(), Toast.LENGTH_LONG).show()
                                    if (code == androidx.biometric.BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
                                        BiometricSecurityManager.openBiometricEnrollmentSettings(context)
                                    }
                                },
                                onFailed = {
                                    Toast.makeText(context, "Fingerprint not recognized. Try scanning again.", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    } else {
                        viewModel.disableBiometricForModule(context, module)
                        Toast.makeText(context, "Biometric authentication disabled.", Toast.LENGTH_SHORT).show()
                    }
                }
            )

            // Toggle Item 2: Verify for Orders & Payments
            SecurityToggleItem(
                icon = Icons.Filled.Shield,
                title = "Verify for Orders & Payments",
                subtitle = "Require biometric authentication before confirming fuel orders or checkout",
                checked = verifyForOrders,
                onCheckedChange = { verifyForOrders = it }
            )

            // Toggle Item 3: Quick App Launch Lock
            SecurityToggleItem(
                icon = Icons.Filled.AccessTime,
                title = "Quick App Launch Lock",
                subtitle = "Auto-lock app when closed or minimized",
                checked = quickAppLaunchLock,
                onCheckedChange = { quickAppLaunchLock = it }
            )

            // Section: ADDITIONAL SECURITY OPTIONS
            Text(
                text = "ADDITIONAL SECURITY OPTIONS",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                ),
                color = MutedGray
            )

            // Navigable Item 1: Change Security PIN / Passcode
            SecurityNavItem(
                icon = Icons.Filled.Lock,
                title = "Change Security PIN / Passcode",
                subtitle = null,
                onClick = { }
            )

            // Navigable Item 2: Trusted Devices & Sessions
            SecurityNavItem(
                icon = Icons.Filled.Smartphone,
                title = "Trusted Devices & Sessions",
                subtitle = "1 Active Session (Lahore, PK)",
                onClick = { }
            )

            // Navigable Item 3: Biometric Login History
            SecurityNavItem(
                icon = Icons.Filled.History,
                title = "Biometric Login History",
                subtitle = null,
                onClick = { }
            )

            // Bottom Action Area
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        viewModel.disableBiometricForModule(context, module)
                        Toast.makeText(context, "Biometrics disabled.", Toast.LENGTH_SHORT).show()
                    },
                    enabled = isBioEnabled,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, RedColor),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RedColor)
                ) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Disable Biometrics",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
                Text(
                    text = "Biometrics are stored securely on your device and never shared.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedGray,
                    modifier = Modifier.width(180.dp),
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

@Composable
private fun SecurityToggleItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = CardColor,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = TealAccent,
                modifier = Modifier.size(24.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedGray
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = TealAccent,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = Color(0xFF374151)
                )
            )
        }
    }
}

@Composable
private fun SecurityNavItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = CardColor,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = CyanAccent,
                modifier = Modifier.size(24.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedGray
                    )
                }
            }
                        Text(
                text = ">",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
