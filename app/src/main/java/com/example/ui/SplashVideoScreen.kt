package com.example.ui

import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filter

@Composable
fun SplashVideoScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val notificationsGranted = permissions["android.permission.POST_NOTIFICATIONS"] == true
        if (notificationsGranted) {
            Toast.makeText(context, "🔔 Notifications enabled for updates", Toast.LENGTH_SHORT).show()
        }
    }
    var videoFinished by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            permissionLauncher.launch(arrayOf("android.permission.POST_NOTIFICATIONS"))
        } catch (e: Exception) { }
    }

    LaunchedEffect(Unit) {
        // Wait for session to load.
        viewModel.isSessionLoaded.filter { it }.first()

        // Wait for the splash video to finish (with a safety cap).
        var waited = 0
        while (!videoFinished && waited < 15000) {
            delay(100)
            waited += 100
        }

        val user = viewModel.currentUser.value
        if (user != null) {
            when {
                user.role == "rider" && viewModel.isRiderProfileIncomplete(user) -> viewModel.navigateTo("rider_complete_profile")
                user.role == "rider" -> viewModel.navigateTo("rider_home")
                user.role == "admin" -> viewModel.navigateTo("admin_dashboard")
                else -> viewModel.navigateTo("customer_home")
            }
        } else {
            viewModel.navigateTo("login_customer")
        }
    }

    AndroidView(
        factory = { ctx ->
            VideoView(ctx).apply {
                setVideoURI(Uri.parse("android.resource://${ctx.packageName}/raw/splash_video"))
                setOnPreparedListener { mp ->
                    mp.isLooping = false
                    mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
                    start()
                }
                setOnCompletionListener { videoFinished = true }
                setOnErrorListener { _, _, _ ->
                    videoFinished = true
                    true
                }
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}
