package com.example.security

import android.os.Build
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions

/** Remote device records are UID-owned security state, separate from Room analytics sessions. */
class DeviceSecurityRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    data class Session(
        val id: String,
        val deviceLabel: String,
        val createdAt: Timestamp?,
        val lastActive: Timestamp?,
        val trusted: Boolean,
        val revoked: Boolean
    )

    fun observeSessions(onSessions: (List<Session>) -> Unit, onCurrentSessionRevoked: () -> Unit): ListenerRegistration? {
        val uid = auth.currentUser?.uid ?: return null
        val currentSessionId = currentSessionId(uid)
        return firestore.collection("user_sessions").whereEqualTo("uid", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val sessions = snapshot.documents.map { document ->
                    Session(
                        id = document.id,
                        deviceLabel = document.getString("deviceLabel") ?: "Android device",
                        createdAt = document.getTimestamp("createdAt"),
                        lastActive = document.getTimestamp("lastActive"),
                        trusted = document.getBoolean("trusted") ?: false,
                        revoked = document.getBoolean("revoked") ?: false
                    )
                }
                onSessions(sessions.filterNot { it.revoked }.sortedByDescending { it.lastActive?.toDate()?.time ?: 0L })
                if (sessions.any { it.id == currentSessionId && it.revoked }) onCurrentSessionRevoked()
            }
    }

    fun registerOrRefreshCurrentSession(onComplete: (Boolean) -> Unit = {}) {
        val uid = auth.currentUser?.uid ?: run { onComplete(false); return }
        firestore.collection("user_sessions").document(currentSessionId(uid)).set(
            mapOf(
                "uid" to uid,
                "deviceLabel" to "${Build.MANUFACTURER} ${Build.MODEL}".take(80),
                "platform" to "android",
                "createdAt" to FieldValue.serverTimestamp(),
                "lastActive" to FieldValue.serverTimestamp(),
                "trusted" to true,
                "revoked" to false
            ), SetOptions.merge()
        ).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun touchCurrentSession() {
        val uid = auth.currentUser?.uid ?: return
        firestore.collection("user_sessions").document(currentSessionId(uid))
            .update("lastActive", FieldValue.serverTimestamp())
    }

    fun revokeSession(sessionId: String, onComplete: (Boolean) -> Unit = {}) {
        if (auth.currentUser?.uid == null) { onComplete(false); return }
        firestore.collection("user_sessions").document(sessionId)
            .update(mapOf("revoked" to true, "trusted" to false, "revokedAt" to FieldValue.serverTimestamp()))
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun revokeOtherSessions(onComplete: (Boolean) -> Unit = {}) {
        val uid = auth.currentUser?.uid ?: run { onComplete(false); return }
        val ownId = currentSessionId(uid)
        firestore.collection("user_sessions").whereEqualTo("uid", uid).get()
            .addOnSuccessListener { snapshot ->
                val updates = snapshot.documents.filter { it.id != ownId && it.getBoolean("revoked") != true }
                if (updates.isEmpty()) { onComplete(true); return@addOnSuccessListener }
                val batch = firestore.batch()
                updates.forEach { batch.update(it.reference, mapOf("revoked" to true, "trusted" to false, "revokedAt" to FieldValue.serverTimestamp())) }
                batch.commit().addOnCompleteListener { onComplete(it.isSuccessful) }
            }
            .addOnFailureListener { onComplete(false) }
    }

    fun recordSuccessfulLogin() {
        val uid = auth.currentUser?.uid ?: return
        firestore.collection("user_login_history").add(
            mapOf(
                "uid" to uid,
                "event" to "login_success",
                "platform" to "android",
                "deviceLabel" to "${Build.MANUFACTURER} ${Build.MODEL}".take(80),
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
    }

    private fun currentSessionId(uid: String): String =
        "${uid}_${Build.FINGERPRINT.hashCode().toUInt().toString(16)}"
}
