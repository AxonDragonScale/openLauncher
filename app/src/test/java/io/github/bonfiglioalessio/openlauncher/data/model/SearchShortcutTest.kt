package io.github.bonfiglioalessio.openlauncher.data.model

import android.os.Process
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SearchShortcutTest {

    private val app = AppInfo(
        appLabel = "Camera",
        packageName = "com.test.camera",
        activityClassName = "com.test.camera.Main",
        userHandle = Process.myUserHandle(),
    )

    private fun shortcut(label: String, longLabel: String? = null, id: String = label) =
        SearchShortcut(shortcutId = id, label = label, longLabel = longLabel, app = app)

    private fun labels(query: String, shortcuts: List<SearchShortcut>, limit: Int = MAX_SEARCH_SHORTCUTS) =
        matchSearchShortcuts(query, shortcuts, limit).map { it.label }

    @Test
    fun `blank query matches nothing`() {
        assertTrue(labels("  ", listOf(shortcut("Scan"))).isEmpty())
    }

    @Test
    fun `one letter matches word starts but not letters inside a label`() {
        val shortcuts = listOf(shortcut("Messages"), shortcut("Scan QR code"), shortcut("New selfie"))
        assertEquals(listOf("Scan QR code", "New selfie"), labels("s", shortcuts))
    }

    @Test
    fun `longer queries also match inside a label`() {
        val shortcuts = listOf(shortcut("Messages"), shortcut("Start timer"))
        assertEquals(listOf("Messages"), labels("sag", shortcuts))
    }

    @Test
    fun `label prefix ranks above a later word`() {
        val shortcuts = listOf(shortcut("Quick scan"), shortcut("Scan document"))
        assertEquals(listOf("Scan document", "Quick scan"), labels("scan", shortcuts))
    }

    @Test
    fun `long label is matched too`() {
        val shortcuts = listOf(shortcut("Selfie", longLabel = "Take a selfie video"))
        assertEquals(listOf("Selfie"), labels("video", shortcuts))
    }

    @Test
    fun `accents are ignored`() {
        assertEquals(listOf("Caffè"), labels("caffe", listOf(shortcut("Caffè"))))
    }

    @Test
    fun `results are capped at the limit`() {
        val shortcuts = (1..12).map { shortcut("Scan $it") }
        assertEquals(3, labels("scan", shortcuts, limit = 3).size)
    }

    @Test
    fun `key is unique per profile`() {
        val work = app.copy(userSerialNumber = 10L)
        val personal = shortcut("Scan", id = "scan")
        val inWork = SearchShortcut(shortcutId = "scan", label = "Scan", app = work)
        assertNotEquals(personal.key, inWork.key)
    }

    @Test
    fun `duplicate labels on the same app collapse without consuming limit slots`() {
        val shortcuts = listOf(
            shortcut("Search", longLabel = "Old", id = "search_1"),
            shortcut("search", longLabel = "Search videos", id = "search_2"),
            shortcut("Search", longLabel = "Extra", id = "search_3"),
            shortcut("Search channel", id = "search_4"),
        )
        val matched = matchSearchShortcuts("search", shortcuts, limit = 2)
        assertEquals(2, matched.size)
        assertEquals("Search", matched[0].label)
        assertEquals("Search channel", matched[1].label)
    }

    @Test
    fun `same shortcut label on different apps or profiles is kept`() {
        val otherApp = app.copy(appLabel = "Instagram", packageName = "com.instagram.android")
        val workApp = app.copy(userSerialNumber = 10L, isWorkProfile = true)
        val shortcuts = listOf(
            shortcut("Camera", id = "cam_1"),
            SearchShortcut(shortcutId = "cam_2", label = "Camera", app = otherApp),
            SearchShortcut(shortcutId = "cam_3", label = "Camera", app = workApp),
        )
        val matched = matchSearchShortcuts("camera", shortcuts)
        assertEquals(3, matched.size)
    }
}
