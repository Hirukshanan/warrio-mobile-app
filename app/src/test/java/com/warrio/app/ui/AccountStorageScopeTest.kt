package com.warrio.app.ui

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountStorageScopeTest {
    @Test
    fun differentAccountsUseDifferentPreferenceFiles() {
        assertNotEquals(
            accountPreferencesFileName("account-one"),
            accountPreferencesFileName("account-two"),
        )
    }

    @Test
    fun sameAccountUsesSamePreferenceFileAfterSignInAgain() {
        assertEquals(
            accountPreferencesFileName("stable-user-id"),
            accountPreferencesFileName("stable-user-id"),
        )
    }
}
