package com.warrio.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountRestoreGateTest {
    @Test
    fun restoredAccountShowsLoadingUntilItsDataIsReloaded() {
        assertTrue(shouldShowAccountRestoreLoading("account-one", accountDataLoaded = false))
        assertFalse(shouldShowAccountRestoreLoading("account-one", accountDataLoaded = true))
    }

    @Test
    fun restoredLocalDataOpensAccountWhileCloudSyncIsStillPending() {
        // The loading gate depends on local restore only; remote sync runs afterward.
        assertFalse(shouldShowAccountRestoreLoading("firebase-user", accountDataLoaded = true))
    }

    @Test
    fun cachedFirebaseSessionStartsAtDashboardWithoutNetwork() {
        assertEquals(
            WarrioDestination.Dashboard.route,
            startDestinationForAccount("cached-firebase-user"),
        )
    }

    @Test
    fun noRestoredAccountKeepsSignInScreenAvailable() {
        assertFalse(shouldShowAccountRestoreLoading(null, accountDataLoaded = false))
    }
}
