package com.warrio.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WarrantyReminderAccountSelectionTest {
    @Test
    fun rebootRestoresRemindersForOnlyTheCurrentlyActiveAccount() {
        val previouslyUsedAccounts = setOf("account-one", "account-two")
        val activeAccountId = "account-two"
        val accountsToRestore = accountIdsToRestoreAfterBoot(activeAccountId)

        assertEquals(setOf(activeAccountId), accountsToRestore)
        assertNotEquals(previouslyUsedAccounts, accountsToRestore)
    }

    @Test
    fun switchingAccountsChangesWhichAccountIsRestoredAfterReboot() {
        val firstSignIn = "account-one"
        val switchedSignIn = "account-two"

        assertEquals(setOf(firstSignIn), accountIdsToRestoreAfterBoot(firstSignIn))
        assertEquals(setOf(switchedSignIn), accountIdsToRestoreAfterBoot(switchedSignIn))
    }

    @Test
    fun bootRestoresNoAccountWhenThereIsNoActiveAccount() {
        assertEquals(emptySet<String>(), accountIdsToRestoreAfterBoot(null))
        assertEquals(emptySet<String>(), accountIdsToRestoreAfterBoot(" "))
    }
}
