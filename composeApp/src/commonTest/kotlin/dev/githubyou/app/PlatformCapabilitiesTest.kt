package dev.githubyou.app

import dev.githubyou.model.NotificationReason
import dev.githubyou.model.NotificationSubjectType
import dev.githubyou.model.NotificationThread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlatformCapabilitiesTest {
    @Test
    fun defaultsDescribeSharedCapabilities() {
        val defaults = PlatformCapabilities()
        assertFalse(defaults.usesIosCopy)
        assertFalse(defaults.supportsDynamicColor)
        assertTrue(defaults.supportsDynamicColorToggle)
        assertTrue(defaults.supportsCustomFonts)
        assertFalse(defaults.avoidsKeyboardOnSignIn)
        assertTrue(defaults.supportsOsNotifications)
        assertTrue(defaults.supportsInAppUpdates)
    }

    @Test
    fun sampleThreadHasExpectedNumberForPayloadTests() {
        assertEquals(42, sampleThread().subjectNumber)
        assertEquals(null, sampleThread(subjectType = NotificationSubjectType.CHECK_SUITE).subjectNumber)
    }

    private fun sampleThread(
        subjectType: NotificationSubjectType = NotificationSubjectType.ISSUE,
    ): NotificationThread = NotificationThread(
        id = "t1",
        unread = true,
        reason = NotificationReason.COMMENT,
        updatedAt = "v1",
        subjectTitle = "Title",
        subjectType = subjectType,
        subjectUrl = if (subjectType == NotificationSubjectType.ISSUE) {
            "https://api.github.com/repos/o/r/issues/42"
        } else {
            "https://api.github.com/repos/o/r/check-suites/9"
        },
        latestCommentUrl = null,
        repoFullName = "o/r",
        repoOwner = "o",
        repoName = "r",
    )
}
