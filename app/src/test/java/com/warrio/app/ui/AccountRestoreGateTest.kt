package com.warrio.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountRestoreGateTest {
    @Test
    fun restoredAccountShowsLoadingUntilItsDataIsReloaded() {
        assertTrue(shouldShowAccountRestoreLoading("account-one", accountDataLoaded = false))
        assertFalse(shouldShowAccountRestoreLoading("account-one", accountDataLoaded = true))
    }

    @Test
    fun noRestoredAccountKeepsSignInScreenAvailable() {
        assertFalse(shouldShowAccountRestoreLoading(null, accountDataLoaded = false))
    }
}
