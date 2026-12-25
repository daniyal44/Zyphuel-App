package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope

fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

data class SocialAuthResult(
    val success: Boolean,
    val provider: String,
    val email: String? = null,
    val displayName: String? = null,
    val photoUrl: String? = null,
    val errorMessage: String? = null
)

object SocialAuthManager {

    fun isFirebaseConfigured(context: Context): Boolean {
        return try {
            FirebaseApp.getApps(context).isNotEmpty()
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Compatibility facade. All Google account selection and Firebase token exchange
     * is centralized in `GoogleAuthManager`.
     */
    fun authenticateWithGoogle(
        activity: Activity,
        scope: CoroutineScope,
        webClientId: String = GoogleAuthManager.DEFAULT_WEB_CLIENT_ID,
        onResult: (SocialAuthResult) -> Unit
    ) {
        GoogleAuthManager.signInWithGoogle(
            context = activity.applicationContext,
            activity = activity,
            scope = scope,
            webClientId = webClientId
        ) { success, firebaseUser, email, displayName, photoUrl, errorMessage ->
            onResult(
                SocialAuthResult(
                    success = success && firebaseUser != null,
                    provider = "Google",
                    email = firebaseUser?.email ?: email,
                    displayName = firebaseUser?.displayName ?: displayName,
                    photoUrl = firebaseUser?.photoUrl?.toString() ?: photoUrl,
                    errorMessage = if (success && firebaseUser == null) {
                        "Firebase authentication completed without a user."
                    } else {
                        errorMessage
                    }
                )
            )
        }
    }

}
