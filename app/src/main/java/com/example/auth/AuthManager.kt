package com.example.auth

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * AuthManager provides robust Firebase Authentication lifecycle management,
 * structured auth state tracking, and end-to-end diagnostic logging for
 * Google Sign-In redirect workflows.
 */
class AuthManager private constructor(private val context: Context) {

    private val tag = "AuthManager"
    private var firebaseAuth: FirebaseAuth? = null

    // Sealed interface for precise UI authentication state tracking
    sealed interface FirebaseAuthState {
        object Unauthenticated : FirebaseAuthState
        object Loading : FirebaseAuthState
        data class Authenticated(val user: FirebaseUser) : FirebaseAuthState
        data class Error(val message: String, val cause: Throwable? = null) : FirebaseAuthState
    }

    private val _authStateFlow = MutableStateFlow<FirebaseAuthState>(FirebaseAuthState.Unauthenticated)
    val authStateFlow: StateFlow<FirebaseAuthState> = _authStateFlow.asStateFlow()

    private val _currentUserState = MutableStateFlow<FirebaseUser?>(null)
    val currentUserState: StateFlow<FirebaseUser?> = _currentUserState.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    init {
        initialize()
    }

    private fun initialize() {
        Log.i(tag, "--> [AuthManager.initialize] Starting Firebase Authentication engine check...")
        try {
            if (FirebaseApp.getApps(context).isNotEmpty()) {
                val auth = FirebaseAuth.getInstance()
                firebaseAuth = auth
                val initialUser = auth.currentUser
                _currentUserState.value = initialUser
                _authStateFlow.value = if (initialUser != null) {
                Log.i(tag, "Firebase session available.")
                    FirebaseAuthState.Authenticated(initialUser)
                } else {
                    Log.i(tag, "[AuthManager.initialize] No active session found. Auth state: Unauthenticated.")
                    FirebaseAuthState.Unauthenticated
                }

                auth.addAuthStateListener { updatedAuth ->
                    val user = updatedAuth.currentUser
                    _currentUserState.value = user
                    _authStateFlow.value = if (user != null) {
                        Log.i(tag, "Firebase user session is active.")
                        FirebaseAuthState.Authenticated(user)
                    } else {
                        Log.i(tag, "[AuthManager.addAuthStateListener] User signed out / null session.")
                        FirebaseAuthState.Unauthenticated
                    }
                }
            } else {
                Log.w(tag, "[AuthManager.initialize] FirebaseApp not initialized on context. Standalone authentication active.")
                _authStateFlow.value = FirebaseAuthState.Unauthenticated
            }
        } catch (e: Exception) {
            Log.e(tag, "[AuthManager.initialize] Error initializing FirebaseAuth", e)
            _authStateFlow.value = FirebaseAuthState.Error("Failed to initialize Firebase Auth: ${e.message}", e)
        }
    }

    fun isFirebaseReady(): Boolean {
        return firebaseAuth != null && FirebaseApp.getApps(context).isNotEmpty()
    }

    fun getCurrentUser(): FirebaseUser? {
        return firebaseAuth?.currentUser ?: _currentUserState.value
    }

    /**
     * Authenticates with Firebase using a Google ID Token credential with extensive trace logging.
     */
    fun signInWithGoogleToken(
        idToken: String,
        scope: CoroutineScope = CoroutineScope(Dispatchers.IO),
        onComplete: (success: Boolean, user: FirebaseUser?, error: String?) -> Unit
    ) {
        val callbackDelivered = java.util.concurrent.atomic.AtomicBoolean(false)
        fun deliver(success: Boolean, user: FirebaseUser?, error: String?) {
            if (callbackDelivered.compareAndSet(false, true)) onComplete(success, user, error)
        }

        _isProcessing.value = true
        _authStateFlow.value = FirebaseAuthState.Loading
        val auth = firebaseAuth
        if (auth == null) {
            val message = "Firebase Auth is not initialized."
            _isProcessing.value = false
            _authStateFlow.value = FirebaseAuthState.Error(message)
            deliver(false, null, message)
            return
        }
        if (idToken.isBlank()) {
            val message = "Google did not return a valid ID token."
            _isProcessing.value = false
            _authStateFlow.value = FirebaseAuthState.Error(message)
            deliver(false, null, message)
            return
        }

        scope.launch {
            try {
                val credential = GoogleAuthProvider.getCredential(idToken, null)
                auth.signInWithCredential(credential).addOnCompleteListener { task ->
                    _isProcessing.value = false
                    if (task.isSuccessful) {
                        val user = task.result?.user
                        if (user != null) {
                            _currentUserState.value = user
                            _authStateFlow.value = FirebaseAuthState.Authenticated(user)
                            deliver(true, user, null)
                        } else {
                            val message = "Firebase authentication completed without a user."
                            _authStateFlow.value = FirebaseAuthState.Error(message)
                            deliver(false, null, message)
                        }
                    } else {
                        val error = task.exception
                        val message = error?.localizedMessage ?: "Firebase Google authentication failed."
                        _authStateFlow.value = FirebaseAuthState.Error(message, error)
                        deliver(false, null, message)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _isProcessing.value = false
                throw e
            } catch (e: Exception) {
                _isProcessing.value = false
                val message = e.localizedMessage ?: "Google credential authentication failed."
                _authStateFlow.value = FirebaseAuthState.Error(message, e)
                deliver(false, null, message)
            }
        }
    }

    /**
     * Signs out user and transitions state back to Unauthenticated.
     */
    fun signOut(onComplete: (() -> Unit)? = null) {
        Log.i(tag, "--> [AuthManager.signOut] Signing out user...")
        _isProcessing.value = true
        try {
            firebaseAuth?.signOut()
            _currentUserState.value = null
            _authStateFlow.value = FirebaseAuthState.Unauthenticated
            Log.i(tag, "✅ [AuthManager.signOut] Session terminated successfully.")
        } catch (e: Exception) {
            Log.e(tag, "❌ [AuthManager.signOut] Error during sign out", e)
        } finally {
            _isProcessing.value = false
            onComplete?.invoke()
        }
    }

    companion object {
        @Volatile
        private var instance: AuthManager? = null

        fun getInstance(context: Context): AuthManager {
            return instance ?: synchronized(this) {
                instance ?: AuthManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
