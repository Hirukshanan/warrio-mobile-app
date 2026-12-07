package com.warrio.app.auth

import java.security.MessageDigest

/**
 * Local-only implementation used by ViewModel unit tests. The app's login routes
 * provide the Firebase-backed implementation.
 */
class FakeAuthRepository(
    private val shouldFail: Boolean = false,
) : AuthRepository {
    override suspend fun signIn(email: String, password: String): AuthResult {
        if (shouldFail) {
            return AuthResult.Failure("Unable to sign in. Please try again.")
        }

        return AuthResult.Success(
            AuthSession(
                userId = stableFakeUserId(email),
                email = email.trim(),
                displayName = null,
            ),
        )
    }

    override suspend fun register(
        displayName: String,
        email: String,
        password: String,
    ): AuthResult {
        if (shouldFail) {
            return AuthResult.Failure("Unable to create the account. Please try again.")
        }

        return AuthResult.Success(
            AuthSession(
                userId = stableFakeUserId(email),
                email = email.trim(),
                displayName = displayName.trim(),
            ),
        )
    }
}

internal fun stableFakeUserId(email: String): String {
    val normalizedEmail = email.trim().lowercase()
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(normalizedEmail.toByteArray(Charsets.UTF_8))
    return "fake-${digest.joinToString("") { byte -> "%02x".format(byte) }}"
}

