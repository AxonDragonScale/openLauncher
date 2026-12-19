package io.github.bonfiglioalessio.openlauncher.data.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.service.notification.StatusBarNotification
import io.github.bonfiglioalessio.openlauncher.service.resolveNotificationContentIntent
import io.mockk.every
import io.mockk.mockk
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

    @Test
    fun `resolveNotificationContentIntent reads the matching live notification content intent`() {
        val expected = mockk<PendingIntent>()
        val matching = statusBarNotification(
            key = "0|com.reddit.frontpage|42|null|1000",
            notification = Notification().apply { contentIntent = expected },
        )
        val other = statusBarNotification(
            key = "0|com.example.other|1|null|1001",
            notification = Notification().apply { contentIntent = mockk() },
        )

        assertSame(
            expected,
            resolveNotificationContentIntent(
                "0|com.reddit.frontpage|42|null|1000",
                listOf(other, matching),
            ),
        )
        assertNull(resolveNotificationContentIntent("missing", listOf(other, matching)))
        assertNull(resolveNotificationContentIntent("", listOf(matching)))
        assertNull(
            resolveNotificationContentIntent(
                "0|com.example.nullintent|1|null|1002",
                listOf(statusBarNotification("0|com.example.nullintent|1|null|1002", Notification())),
            ),
        )
    }

    private fun statusBarNotification(key: String, notification: Notification): StatusBarNotification =
        mockk {
            every { this@mockk.key } returns key
            every { this@mockk.notification } returns notification
        }
}
