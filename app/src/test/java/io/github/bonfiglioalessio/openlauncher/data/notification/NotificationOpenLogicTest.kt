package io.github.bonfiglioalessio.openlauncher.data.notification

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class NotificationOpenLogicTest {

    @Test
    fun `NotificationPreviewStore openNotification forwards context and key to the hook`() {
        val app = RuntimeEnvironment.getApplication()
        try {
            assertFalse(NotificationPreviewStore.openNotification(app, "k1"))

            var seenContext: Context? = null
            var seenKey: String? = null
            var result = false
            NotificationPreviewStore.registerOpenHook { context, key ->
                seenContext = context
                seenKey = key
                result
            }

            assertFalse(NotificationPreviewStore.openNotification(app, "k1"))
            assertSame(app, seenContext)
            assertEquals("k1", seenKey)

            result = true
            assertTrue(NotificationPreviewStore.openNotification(app, "k2"))
            assertEquals("k2", seenKey)

            seenKey = null
            assertFalse(NotificationPreviewStore.openNotification(app, "  "))
            assertNull(seenKey)

            NotificationPreviewStore.registerOpenHook(null)
            assertFalse(NotificationPreviewStore.openNotification(app, "k1"))
        } finally {
            NotificationPreviewStore.registerOpenHook(null)
        }
    }
}
