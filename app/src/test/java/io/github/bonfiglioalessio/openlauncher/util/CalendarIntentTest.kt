package io.github.bonfiglioalessio.openlauncher.util

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalendarIntentTest {

    @Test
    fun `buildCalendarEventIntents prioritizes preferred package then untargeted fallbacks`() {
        val intents = buildCalendarEventIntents(
            eventId = 42L,
            startMillis = 1_700_000_000_000L,
            endMillis = 1_700_000_003_600_000L,
            preferredPackage = "org.fossify.calendar",
        )
        assertEquals(4, intents.size)
        assertEquals(Intent.ACTION_VIEW, intents[0].action)
        assertEquals("org.fossify.calendar", intents[0].`package`)
        assertEquals("content://com.android.calendar/events/42", intents[0].dataString)
        assertEquals("org.fossify.calendar", intents[1].`package`)
        assertEquals("content://com.android.calendar/time/1700000000000", intents[1].dataString)
        assertNull(intents[2].`package`)
        assertEquals("content://com.android.calendar/events/42", intents[2].dataString)
        assertNull(intents[3].`package`)
        assertEquals("content://com.android.calendar/time", intents[3].dataString)
    }

    @Test
    fun `buildCalendarEventIntents returns only untargeted intents when preferred package is blank`() {
        val intents = buildCalendarEventIntents(
            eventId = 7L,
            startMillis = 1_700_000_000_000L,
            endMillis = 1_700_000_003_600_000L,
            preferredPackage = "   ",
        )
        assertEquals(2, intents.size)
        assertNull(intents[0].`package`)
        assertNull(intents[1].`package`)
    }
}
