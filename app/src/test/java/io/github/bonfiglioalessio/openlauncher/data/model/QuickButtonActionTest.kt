package io.github.bonfiglioalessio.openlauncher.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickButtonActionTest {

    @Test
    fun `built-in actions round-trip through storage values`() {
        for (action in QuickButtonAction.builtInActions) {
            val stored = action.toStorageValue()
            assertTrue(QuickButtonAction.isBuiltInId(stored))
            assertEquals(action, QuickButtonAction.fromStorageValue(stored, QuickButtonAction.None))
        }
        assertFalse(QuickButtonAction.isBuiltInId("app:com.example.app|0"))
        assertFalse(QuickButtonAction.isBuiltInId("unknown"))
    }

    @Test
    fun `LaunchApp round-trips and malformed values fall back to default`() {
        val personal = QuickButtonAction.LaunchApp("com.example.camera|0")
        assertEquals(
            personal,
            QuickButtonAction.fromStorageValue(personal.toStorageValue(), DEFAULT_QUICK_BUTTON_TAP),
        )

        val work = QuickButtonAction.LaunchApp("com.example.mail|10")
        assertEquals(
            work,
            QuickButtonAction.fromStorageValue("app:com.example.mail|10", DEFAULT_QUICK_BUTTON_SWIPE_UP),
        )

        assertEquals(DEFAULT_QUICK_BUTTON_TAP, QuickButtonAction.fromStorageValue(null, DEFAULT_QUICK_BUTTON_TAP))
        assertEquals(DEFAULT_QUICK_BUTTON_TAP, QuickButtonAction.fromStorageValue("", DEFAULT_QUICK_BUTTON_TAP))
        assertEquals(DEFAULT_QUICK_BUTTON_TAP, QuickButtonAction.fromStorageValue("   ", DEFAULT_QUICK_BUTTON_TAP))
        assertEquals(DEFAULT_QUICK_BUTTON_TAP, QuickButtonAction.fromStorageValue("bogus", DEFAULT_QUICK_BUTTON_TAP))
        assertEquals(DEFAULT_QUICK_BUTTON_TAP, QuickButtonAction.fromStorageValue("app:", DEFAULT_QUICK_BUTTON_TAP))
        assertEquals(DEFAULT_QUICK_BUTTON_TAP, QuickButtonAction.fromStorageValue("app:com.no.pipe", DEFAULT_QUICK_BUTTON_TAP))
    }

    @Test
    fun `permission flags match LockScreen and Hub`() {
        assertTrue(QuickButtonAction.LockScreen.requiresAccessibility)
        assertFalse(QuickButtonAction.Search.requiresAccessibility)
        assertFalse(QuickButtonAction.Hub.requiresAccessibility)

        assertTrue(QuickButtonAction.Hub.requiresNotificationAccess)
        assertFalse(QuickButtonAction.LockScreen.requiresNotificationAccess)
        assertFalse(QuickButtonAction.WebSearch.requiresNotificationAccess)
        assertFalse(QuickButtonAction.ExpandNotifications.requiresNotificationAccess)
        assertFalse(QuickButtonAction.ExpandNotifications.requiresAccessibility)
        assertFalse(QuickButtonAction.EditQuickButton.requiresNotificationAccess)
        assertFalse(QuickButtonAction.EditQuickButton.requiresAccessibility)
        assertEquals(QuickButtonAction.EditQuickButton, DEFAULT_QUICK_BUTTON_LONG_PRESS)
    }
}
