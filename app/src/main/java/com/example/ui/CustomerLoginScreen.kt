package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hide
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.util.DebugLogger
import com.example.ui.LoginPlaceholderIcons as Icons

private val ZyphuelLightBackground = Color(0xFFF8FAFC)
private val ZyphuelCardBorder = Color(0xFFE2E8F0)
private val ZyphuelBlueDark = Color(0xFF0F2B48)
private val ZyphuelBluePrimary = Color(0xFF0284C7)
private val ZyphuelTextSecondary = Color(0xFF64748B)
private val ZyphuelBluePrimaryTint = ZyphuelBluePrimary.copy(alpha = 0.12f)

@Composable
fun CustomerLoginScreen(onForgotPassword: () -> Unit = {}, onSignIn: () -> Unit = {}) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    DebugLogger.i("CustomerLoginScreen", "Rendering customer login screen")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ZyphuelLightBackground)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Customer Login Form",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = ZyphuelBlueDark
                ),
                textAlign = androidx.compose.ui.text.style.TextAlign.Start
            )

            Spacer(modifier = Modifier.height(18.dp))

            OutlinedTextFieldCard(
                icon = Icons.icEmailPlaceholder,
                placeholder = "Email Address",
                value = email,
                onValueChange = { email = it }
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextFieldCard(
                icon = Icons.icLockPlaceholder,
                placeholder = "Password",
                value = password,
                onValueChange = { password = it },
                passwordVisible = passwordVisible,
                onToggleVisibility = { passwordVisible = !passwordVisible }
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "Forgot Password?",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        color = ZyphuelBluePrimary
                    ),
                    modifier = Modifier.clickable { onForgotPassword() }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = { onSignIn() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp)),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = ZyphuelBluePrimary),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = "Log In",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            DividerWithLabel(label = "OR CONTINUE WITH")

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                text = "Continue with Google",
                icon = Icons.icGoogle,
                onClick = { DebugLogger.i("CustomerLoginScreen", "Google login tapped") }
            )

            Spacer(modifier = Modifier.height(18.dp))

            BiometricLoginRow()

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "Don't have an account? Register as Customer",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = ZyphuelBluePrimary
                ),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
private fun OutlinedTextFieldCard(
    icon: Int,
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    passwordVisible: Boolean = false,
    onToggleVisibility: () -> Unit = {}
) {
    Column {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder, color = ZyphuelTextSecondary) },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(12.dp)),
            shape = RoundedCornerShape(12.dp),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ZyphuelBluePrimary,
                unfocusedBorderColor = ZyphuelCardBorder
            ),
            leadingIcon = {
                Icon(
                    painter = painterResource(id = icon),
                    contentDescription = null,
                    tint = ZyphuelBluePrimary,
                    modifier = Modifier.size(22.dp)
                )
            },
            trailingIcon = {
                if (passwordVisible) {
                    IconButton(onClick = onToggleVisibility) {
                        Icon(
                            imageVector = Icons.Filled.Hide,
                            contentDescription = "Hide password",
                            tint = ZyphuelBluePrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else {
                    IconButton(onClick = onToggleVisibility) {
                        Icon(
                            imageVector = Icons.Filled.Visibility,
                            contentDescription = "Show password",
                            tint = ZyphuelBluePrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.Black)
        )
    }
}

@Composable
private fun DividerWithLabel(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(ZyphuelCardBorder)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                color = ZyphuelTextSecondary,
                letterSpacing = 0.5.sp
            ),
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(ZyphuelCardBorder)
        )
    }
}

@Composable
private fun OutlinedButton(text: String, icon: Int, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(14.dp)),
        colors = androidx.compose.material3.OutlinedButtonDefaults.colors(
            contentColor = Color.Black,
            borderColor = ZyphuelCardBorder
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Icon(
            painter = painterResource(id = icon),
            contentDescription = null,
            tint = Color.Black,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold
            )
        )
    }
}

@Composable
private fun BiometricLoginRow() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(ZyphuelBluePrimaryTint)
                .clickable(onClick = { /* biometric prompt here */ }),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_biometric_icon),
                contentDescription = "Biometric login",
                tint = ZyphuelBluePrimary,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Biometric Login",
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                color = ZyphuelBluePrimary
            )
        )
    }
}
