package com.example.auth

import com.google.android.gms.tasks.TaskCompletionSource
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class GoogleAuthManagerTest {
    @Test
    fun `returns the Firebase user only after token exchange succeeds`() = runTest {
        val receivedTokens = mutableListOf<String>()
        val user = authenticateGoogleIdToken("google-id-token") { token ->
            receivedTokens += token
            "firebase-user"
        }

        assertEquals(listOf("google-id-token"), receivedTokens)
        assertEquals("firebase-user", user)
    }

    @Test
    fun `Firebase rejection propagates instead of reporting success`() = runTest {
        val rejection = IllegalStateException("Firebase rejected token")

        val thrown = assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking {
                authenticateGoogleIdToken("rejected-token") { throw rejection }
            }
        }

        assertSame(rejection, thrown)
    }

    @Test
    fun `successful task with missing Firebase user is a failure`() = runTest {
        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking {
                authenticateGoogleIdToken<String>("google-id-token") { null }
            }
        }
    }

    @Test
    fun `blank Google token never reaches Firebase`() = runTest {
        var firebaseCalled = false
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking {
                authenticateGoogleIdToken<String>("   ") {
                    firebaseCalled = true
                    "unexpected-user"
                }
            }
        }
        assertFalse(firebaseCalled)
    }

    @Test
    fun `Firebase cancellation is propagated`() = runTest {
        val cancellation = kotlinx.coroutines.CancellationException("Firebase task cancelled")
        val thrown = assertThrows(kotlinx.coroutines.CancellationException::class.java) {
            kotlinx.coroutines.runBlocking {
                authenticateGoogleIdToken("google-id-token") { throw cancellation }
            }
        }
        assertSame(cancellation, thrown)
    }

    @Test
    fun `Firebase task is awaited rather than returning before authentication`() = runTest {
        val firebaseTask = TaskCompletionSource<String>()
        val result = async { firebaseTask.task.awaitGoogleAuthTask() }
        runCurrent()
        assertFalse(result.isCompleted)

        firebaseTask.setResult("firebase-user")
        assertEquals("firebase-user", result.await())
    }
}
