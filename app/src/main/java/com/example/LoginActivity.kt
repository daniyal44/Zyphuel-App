package com.example

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.example.auth.GoogleAuthManager
import com.example.ui.AuthScreen
import com.example.ui.MainViewModel
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * LoginActivity implementing the Android Credential Manager API with Google Auth providers.
 * Correctly retrieves and authenticates real device accounts via GoogleIdTokenCredential
 * and authenticates with Firebase Auth without fallback to mock or placeholder data.
 */
class LoginActivity : FragmentActivity() {


    private lateinit var viewModel: MainViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()


        viewModel = ViewModelProvider(
            this,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                    return MainViewModel(application) as T
                }
            }
        )[MainViewModel::class.java]

        val targetRole = intent.getStringExtra(EXTRA_TARGET_ROLE) ?: "customer"
        val isRegister = intent.getBooleanExtra(EXTRA_IS_REGISTER, false)
        val autoTriggerGoogle = intent.getBooleanExtra(EXTRA_AUTO_TRIGGER_GOOGLE, false)

        if (autoTriggerGoogle) {
            launchCredentialManagerGoogleSignIn(targetRole = targetRole)
        }

        setContent {
            MyApplicationTheme {
                AuthScreen(
                    viewModel = viewModel,
                    isRegister = isRegister,
                    isRider = (targetRole.lowercase() == "rider")
                )
            }
        }
    }

    /**
     * Executes the Credential Manager API request with GetGoogleIdOption to authenticate
     * real device accounts using the configured Google Web Client ID.
     */
    fun launchCredentialManagerGoogleSignIn(
        targetRole: String = "customer",
        onCompleted: ((success: Boolean, email: String?, displayName: String?, errorMessage: String?) -> Unit)? = null
    ) {
        val completionDelivered = AtomicBoolean(false)
        fun deliverCompletion(success: Boolean, email: String?, name: String?, error: String?) {
            if (completionDelivered.compareAndSet(false, true)) {
                onCompleted?.invoke(success, email, name, error)
            }
        }

        GoogleAuthManager.signInWithGoogle(
            context = applicationContext,
            activity = this,
            scope = lifecycleScope,
            targetRole = targetRole
        ) { success, firebaseUser, email, displayName, photoUrl, error ->
            if (!success || firebaseUser == null) {
                val message = error ?: "Google sign-in was not authenticated by Firebase."
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                deliverCompletion(false, null, null, message)
                return@signInWithGoogle
            }

            val authenticatedEmail = firebaseUser.email ?: email.orEmpty()
            val authenticatedName = firebaseUser.displayName
                ?: displayName
                ?: authenticatedEmail.substringBefore("@")
            viewModel.loginWithSocialAccount(
                provider = "Google",
                socialEmail = authenticatedEmail,
                socialName = authenticatedName,
                profilePicUrl = firebaseUser.photoUrl?.toString() ?: photoUrl,
                targetRole = targetRole,
                uid = firebaseUser.uid,
                onFailure = { message ->
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    deliverCompletion(false, null, null, message)
                }
            ) { user ->
                viewModel.completeLogin(user)
                setResult(Activity.RESULT_OK, Intent().apply {
                    putExtra(EXTRA_USER_EMAIL, authenticatedEmail)
                    putExtra(EXTRA_USER_NAME, authenticatedName)
                    putExtra(EXTRA_USER_ROLE, user.role)
                    putExtra(EXTRA_USER_UID, firebaseUser.uid)
                })
                Toast.makeText(this, "Welcome back, ${user.name}! 🚀", Toast.LENGTH_SHORT).show()
                deliverCompletion(true, authenticatedEmail, authenticatedName, null)
                finish()
            }
        }
    }

    companion object {
        private const val TAG = "LoginActivity"

        const val EXTRA_TARGET_ROLE = "extra_target_role"
        const val EXTRA_IS_REGISTER = "extra_is_register"
        const val EXTRA_AUTO_TRIGGER_GOOGLE = "extra_auto_trigger_google"

        const val EXTRA_USER_EMAIL = "extra_user_email"
        const val EXTRA_USER_NAME = "extra_user_name"
        const val EXTRA_USER_ROLE = "extra_user_role"
        const val EXTRA_USER_UID = "extra_user_uid"

        fun createIntent(
            context: Context,
            targetRole: String = "customer",
            isRegister: Boolean = false,
            autoTriggerGoogle: Boolean = false
        ): Intent {
            return Intent(context, LoginActivity::class.java).apply {
                putExtra(EXTRA_TARGET_ROLE, targetRole)
                putExtra(EXTRA_IS_REGISTER, isRegister)
                putExtra(EXTRA_AUTO_TRIGGER_GOOGLE, autoTriggerGoogle)
            }
        }
    }
}
