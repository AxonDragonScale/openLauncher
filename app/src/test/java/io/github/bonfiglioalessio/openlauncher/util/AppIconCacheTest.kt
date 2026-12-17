package io.github.bonfiglioalessio.openlauncher.util

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppIconCacheTest {

    @Before
    fun setUp() {
        AppIconCache.clear()
    }

    private fun testBitmap(width: Int = 96, height: Int = 96) =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).asImageBitmap()

    @Test
    fun `cache keys isolate identical packageName across userSerialNumbers`() {
        val personalBmp = testBitmap()
        val workBmp = testBitmap()

        AppIconCache.putForTest("com.chat.app", 0L, 96, personalBmp)
        AppIconCache.putForTest("com.chat.app", 10L, 96, workBmp)

        assertNotNull(AppIconCache.getIfCached("com.chat.app", 0L, 96))
        assertNotNull(AppIconCache.getIfCached("com.chat.app", 10L, 96))

        AppIconCache.evict("com.chat.app", 0L)

        assertNull(AppIconCache.getIfCached("com.chat.app", 0L, 96))
        assertNotNull(AppIconCache.getIfCached("com.chat.app", 10L, 96))
    }

    @Test
    fun `trimMemory reduces or clears cache under memory pressure`() {
        repeat(10) { idx ->
            AppIconCache.putForTest("com.app.$idx", 0L, 96, testBitmap())
        }
        assertTrue(AppIconCache.sizeKb() > 0)

        AppIconCache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)

        assertEquals(0, AppIconCache.sizeKb())
    }

    @Test
    fun `cache respects 3072 KB upper bound`() {
        // 512x512 ARGB_8888 is 1024 KB per icon; putting 5 should evict oldest and stay <= 3072 KB
        repeat(5) { idx ->
            AppIconCache.putForTest("com.big.$idx", 0L, 512, testBitmap(512, 512))
        }
        assertTrue("sizeKb=${AppIconCache.sizeKb()} exceeded 3072", AppIconCache.sizeKb() <= 3072)
    }

    @Test
    fun `iconBitmapSizeKb reflects allocationByteCount across bitmap configs`() {
        val argb = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).asImageBitmap()
        val rgb565 = Bitmap.createBitmap(128, 128, Bitmap.Config.RGB_565).asImageBitmap()

        assertEquals(64, iconBitmapSizeKb(argb))
        assertEquals(32, iconBitmapSizeKb(rgb565))
    }

    @Test
    fun `shouldContinuePrewarm stops before exceeding budget and preserves warm favorites`() {
        assertTrue(shouldContinuePrewarm(currentSizeKb = 2000, incomingSizeKb = 457))
        assertFalse(shouldContinuePrewarm(currentSizeKb = 2000, incomingSizeKb = 458))
        assertFalse(shouldContinuePrewarm(currentSizeKb = AppIconCache.PREWARM_BUDGET_KB))

        // Warm a favorite first, then simulate prewarm loop inserting 512 KB entries up to budget
        AppIconCache.putForTest("com.fav.app", 0L, 256, testBitmap(256, 256)) // 256 KB
        var idx = 0
        while (shouldContinuePrewarm(AppIconCache.sizeKb(), 512)) {
            AppIconCache.putForTest("com.drawer.$idx", 0L, 362, testBitmap(362, 362)) // ~512 KB
            idx++
        }
        assertNotNull(AppIconCache.getIfCached("com.fav.app", 0L, 256))
        assertTrue(AppIconCache.sizeKb() <= AppIconCache.PREWARM_BUDGET_KB)
    }
}
