package io.github.bonfiglioalessio.openlauncher.data.calendar

import android.provider.CalendarContract
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CalendarRepositoryTest {

    @Test
    fun `INSTANCES_SELECTION filters visible, non-deleted, non-canceled, and non-declined rows safely`() {
        val selection = CalendarRepository.INSTANCES_SELECTION

        assertTrue(selection.contains("${CalendarContract.Instances.VISIBLE} = 1"))
        assertTrue(selection.contains("${CalendarContract.Events.DELETED} IS NULL OR ${CalendarContract.Events.DELETED} = 0"))
        assertTrue(
            selection.contains(
                "${CalendarContract.Instances.STATUS} IS NULL OR ${CalendarContract.Instances.STATUS} != ${CalendarContract.Events.STATUS_CANCELED}",
            ),
        )
        assertTrue(
            selection.contains(
                "${CalendarContract.Instances.SELF_ATTENDEE_STATUS} IS NULL OR ${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED}",
            ),
        )
    }

    @Test
    fun `isActiveCalendarInstance accepts active or null-status rows and rejects deleted, canceled, or declined`() {
        assertTrue(
            CalendarRepository.isActiveCalendarInstance(
                deleted = null,
                status = null,
                selfAttendeeStatus = null,
            ),
        )
        assertTrue(
            CalendarRepository.isActiveCalendarInstance(
                deleted = 0,
                status = CalendarContract.Events.STATUS_CONFIRMED,
                selfAttendeeStatus = CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED,
            ),
        )
        assertTrue(
            CalendarRepository.isActiveCalendarInstance(
                deleted = 0,
                status = CalendarContract.Events.STATUS_TENTATIVE,
                selfAttendeeStatus = CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE,
            ),
        )

        assertFalse(
            CalendarRepository.isActiveCalendarInstance(
                deleted = 1,
                status = CalendarContract.Events.STATUS_CONFIRMED,
                selfAttendeeStatus = CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED,
            ),
        )
        assertFalse(
            CalendarRepository.isActiveCalendarInstance(
                deleted = 0,
                status = CalendarContract.Events.STATUS_CANCELED,
                selfAttendeeStatus = CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED,
            ),
        )
        assertFalse(
            CalendarRepository.isActiveCalendarInstance(
                deleted = 0,
                status = CalendarContract.Events.STATUS_CONFIRMED,
                selfAttendeeStatus = CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED,
            ),
        )
    }
}
