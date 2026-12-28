package io.github.bonfiglioalessio.openlauncher.ui.components

import io.github.bonfiglioalessio.openlauncher.data.notification.AppNotificationPreview
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickChipsBadgeTest {

    @Test
    fun `resolveQuickChipAppNotificationCount respects badge flag and profile keys`() {
        val previews = mapOf(
            "com.whatsapp|0" to AppNotificationPreview(appKey = "com.whatsapp|0", summary = "", count = 3),
            "com.whatsapp|10" to AppNotificationPreview(appKey = "com.whatsapp|10", summary = "", count = 7),
            "com.zero|0" to AppNotificationPreview(appKey = "com.zero|0", summary = "", count = 0),
        )

        assertEquals(0, resolveQuickChipAppNotificationCount("com.whatsapp|0", previews, showBadges = false))
        assertEquals(3, resolveQuickChipAppNotificationCount("com.whatsapp|0", previews, showBadges = true))
        assertEquals(7, resolveQuickChipAppNotificationCount("com.whatsapp|10", previews, showBadges = true))
        assertEquals(0, resolveQuickChipAppNotificationCount("com.zero|0", previews, showBadges = true))
        assertEquals(0, resolveQuickChipAppNotificationCount("com.missing|0", previews, showBadges = true))
    }

    @Test
    fun `formatQuickChipAppLabel appends inline count or 99 plus when unread`() {
        assertEquals("WhatsApp", formatQuickChipAppLabel("WhatsApp", 0))
        assertEquals("WhatsApp", formatQuickChipAppLabel("WhatsApp", -1))
        assertEquals("WhatsApp · 3", formatQuickChipAppLabel("WhatsApp", 3))
        assertEquals("WhatsApp · 99", formatQuickChipAppLabel("WhatsApp", 99))
        assertEquals("WhatsApp · 99+", formatQuickChipAppLabel("WhatsApp", 142))
    }
}
