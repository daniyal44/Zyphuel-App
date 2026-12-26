package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executor

internal fun googleCredentialErrorMessage(error: Throwable): String =
    if (error is GetCredentialCancellationException) {
        "Google Sign-In was cancelled."
    } else {
        error.localizedMessage?.takeIf { it.isNotBlank() } ?: "Google Sign-In failed."
    }

private val googleAuthTaskExecutor = Executor { command -> command.run() }

internal suspend fun <T> Task<T>.awaitGoogleAuthTask(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener(googleAuthTaskExecutor) { completed ->
        if (!continuation.isActive) return@addOnCompleteListener
        if (completed.isSuccessful) {
            continuation.resumeWith(Result.success(completed.result))
        } else {
            continuation.resumeWith(
                Result.failure(completed.exception ?: IllegalStateException("Firebase authentication failed."))
            )
        }
    }
}

internal suspend fun <T : Any> authenticateGoogleIdToken(
    idToken: String,
    firebaseSignIn: suspend (String) -> T?
): T {
    require(idToken.isNotBlank()) { "Google did not return a valid ID token." }
    return firebaseSignIn(idToken)
        ?: throw IllegalStateException("Firebase authentication completed without a user.")
}

/**
 * GoogleAuthManager class using the androidx.credentials library.
 * Implements GetCredentialRequest to trigger native Google Account Picker and uses the returned
 * idToken to authenticate with FirebaseAuth.getInstance() according to Android security best practices.
 */
class GoogleAuthManager(private val context: Context) {

    private val credentialManager = CredentialManager.create(context)
    private val firebaseAuth = FirebaseAuth.getInstance()

    fun signInWithGoogle(
        activity: Activity? = null,
        scope: CoroutineScope,
        webClientId: String = DEFAULT_WEB_CLIENT_ID,
        targetRole: String = "customer",
        onResult: (success: Boolean, firebaseUser: FirebaseUser?, email: String?, displayName: String?, photoUrl: String?, errorMessage: String?) -> Unit
    ) {
        Companion.signInWithGoogle(context, activity, scope, webClientId, targetRole, onResult)
    }

    fun signOut() {
        firebaseAuth.signOut()
    }

    fun getCurrentUser(): FirebaseUser? {
        return firebaseAuth.currentUser
    }

    companion object {
        private const val TAG = "GoogleAuthManager"
        const val DEFAULT_WEB_CLIENT_ID = "488422345846-m972okhh2ms29s911apa4t8ih04d3jo1.apps.googleusercontent.com"

        /**
         * Triggers native Google Account Picker via androidx.credentials GetCredentialRequest,
         * extracts idToken from GoogleIdTokenCredential, and authenticates with FirebaseAuth.
         */
        fun signInWithGoogle(
            context: Context,
            activity: Activity? = null,
            scope: CoroutineScope,
            webClientId: String = DEFAULT_WEB_CLIENT_ID,
            targetRole: String = "customer",
            onResult: (success: Boolean, firebaseUser: FirebaseUser?, email: String?, displayName: String?, photoUrl: String?, errorMessage: String?) -> Unit
        ) {
            val callbackDelivered = java.util.concurrent.atomic.AtomicBoolean(false)
            fun deliver(
                success: Boolean,
                user: FirebaseUser? = null,
                email: String? = null,
                displayName: String? = null,
                photoUrl: String? = null,
                error: String? = null
            ) {
                if (callbackDelivered.compareAndSet(false, true)) {
                    onResult(success, user, email, displayName, photoUrl, error)
                }
            }

            scope.launch {
                try {
                    Log.d(TAG, "Starting Google credential selection for role: $targetRole")
                    val act = activity ?: DeviceAccountUtils.findActivity(context)
                    if (act == null) {
                        deliver(false, error = "Unable to find active Activity context for Google Sign-In.")
                        return@launch
                    }

                    val credentialManager = CredentialManager.create(act)
                    val googleSignInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
                    val request = GetCredentialRequest.Builder()
                        .addCredentialOption(googleSignInOption)
                        .build()
                    val result = credentialManager.getCredential(act, request)
                    val credential = result.credential

                    if (credential !is CustomCredential ||
                        credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                    ) {
                        deliver(false, error = "Unsupported credential format returned from Google.")
                        return@launch
                    }

                    val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
                    val idToken = googleCredential.idToken
                    val firebaseUser = authenticateGoogleIdToken(idToken) { selectedIdToken ->
                        FirebaseAuth.getInstance()
                            .signInWithCredential(GoogleAuthProvider.getCredential(selectedIdToken, null))
                            .awaitGoogleAuthTask()
                            .user
                    }

                    val email = firebaseUser.email ?: googleCredential.id
                    val displayName = googleCredential.displayName
                        ?: firebaseUser.displayName
                        ?: email.substringBefore("@")
                    val photoUrl = googleCredential.profilePictureUri?.toString()
                        ?: firebaseUser.photoUrl?.toString()
                    deliver(true, firebaseUser, email, displayName, photoUrl)
                } catch (e: GetCredentialCancellationException) {
                    Log.i(TAG, "Google account selection was cancelled by the user.")
                    deliver(false, error = googleCredentialErrorMessage(e))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.w(TAG, "Google Sign-In failed (${e.javaClass.simpleName}).")
                    deliver(
                        false,
                        error = e.localizedMessage ?: e.message ?: "Google Sign-In failed."
                    )
                }
            }
        }

        fun signOut(context: Context) {
            AuthManager.getInstance(context).signOut()
            FirebaseAuthProvider.getInstance(context).signOut()
        }

        fun getCurrentUser(): FirebaseUser? {
            return FirebaseAuth.getInstance().currentUser
        }
    }
}


