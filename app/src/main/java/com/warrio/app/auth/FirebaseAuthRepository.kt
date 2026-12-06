package com.warrio.app.auth

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.CancellationException
import kotlin.coroutines.resume

class FirebaseAuthRepository private constructor(
    private val auth: FirebaseAuth,
) : AuthRepository {
    override suspend fun signIn(email: String, password: String): AuthResult =
        runCatching {
            val user = auth.signInWithEmailAndPassword(email.trim(), password).awaitResult().user
                ?: return AuthResult.Failure("Sign-in did not return an account. Please try again.")
            AuthResult.Success(user.toSession())
        }.getOrElse { it.toAuthFailure() }

    override suspend fun register(
        displayName: String,
        email: String,
        password: String,
    ): AuthResult = runCatching {
        val user = auth.createUserWithEmailAndPassword(email.trim(), password).awaitResult().user
            ?: return AuthResult.Failure("Account creation did not return an account. Please try again.")
        val name = displayName.trim()
        try {
            user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name).build())
                .awaitResult()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The Firebase account is already created; profile metadata is optional.
        }
        AuthResult.Success(user.toSession().copy(displayName = name))
    }.getOrElse { it.toAuthFailure() }

    companion object {
        fun create(context: Context): AuthRepository {
            if (FirebaseApp.getApps(context).isEmpty()) return FirebaseConfigurationRequiredRepository
            return FirebaseAuthRepository(FirebaseAuth.getInstance())
        }
    }
}

private object FirebaseConfigurationRequiredRepository : AuthRepository {
    override suspend fun signIn(email: String, password: String) =
        AuthResult.Failure("Firebase is not configured. Add the team's google-services.json and try again.")

    override suspend fun register(displayName: String, email: String, password: String) =
        AuthResult.Failure("Firebase is not configured. Add the team's google-services.json and try again.")
}

private fun com.google.firebase.auth.FirebaseUser.toSession() = AuthSession(
    userId = uid,
    email = email.orEmpty(),
    displayName = displayName,
)

private fun Throwable.toAuthFailure(): AuthResult.Failure {
    if (this is CancellationException) throw this
    return when (this) {
    is FirebaseAuthException -> when (errorCode) {
        "ERROR_INVALID_EMAIL" -> AuthResult.Failure("Enter a valid email address.")
        "ERROR_USER_NOT_FOUND", "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" ->
            AuthResult.Failure("The email or password is incorrect.")
        "ERROR_EMAIL_ALREADY_IN_USE" -> AuthResult.Failure("An account already exists for this email.")
        "ERROR_WEAK_PASSWORD" -> AuthResult.Failure("Choose a stronger password.")
        else -> AuthResult.Failure("Firebase sign-in failed. Check your connection and try again.")
    }
    else -> AuthResult.Failure("Firebase sign-in failed. Check your connection and try again.")
    }
}

private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitResult(): T =
    suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            if (!continuation.isActive) return@addOnCompleteListener
            if (task.isSuccessful) {
                @Suppress("UNCHECKED_CAST")
                continuation.resume(task.result as T)
            } else {
                continuation.resumeWith(Result.failure(task.exception ?: IllegalStateException("Firebase request failed")))
            }
        }
    }
