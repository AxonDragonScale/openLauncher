package io.github.bonfiglioalessio.openlauncher.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AssistantSearchEngineTest {

    @Test
    fun `fromId resolves every provider and falls back to Gemini`() {
        for (engine in AssistantSearchEngine.entries) {
            assertEquals(engine, AssistantSearchEngine.fromId(engine.id))
        }
        assertEquals(AssistantSearchEngine.GEMINI, AssistantSearchEngine.fromId(null))
        assertEquals(AssistantSearchEngine.GEMINI, AssistantSearchEngine.fromId(""))
        assertEquals(AssistantSearchEngine.GEMINI, AssistantSearchEngine.fromId("unknown"))
    }

    @Test
    fun `buildSearchUrl encodes queries cleanly for every provider`() {
        assertEquals(
            "https://www.google.com/search?udm=50&q=ciao%20mondo",
            AssistantSearchEngine.GEMINI.buildSearchUrl("  ciao mondo  "),
        )
        assertEquals(
            "https://chatgpt.com/?q=ciao%20mondo",
            AssistantSearchEngine.CHATGPT.buildSearchUrl("ciao mondo"),
        )
        assertEquals(
            "https://www.perplexity.ai/search?q=ciao%20mondo",
            AssistantSearchEngine.PERPLEXITY.buildSearchUrl("ciao mondo"),
        )
        assertEquals(
            "https://claude.ai/new?q=ciao%20mondo",
            AssistantSearchEngine.CLAUDE.buildSearchUrl("ciao mondo"),
        )
        assertEquals(
            "https://duckduckgo.com/?ia=chat&prompt=1&q=ciao%20mondo",
            AssistantSearchEngine.DUCK_AI.buildSearchUrl("ciao mondo"),
        )
        assertEquals(
            "https://chat.mistral.ai/chat?q=ciao%20mondo",
            AssistantSearchEngine.MISTRAL.buildSearchUrl("ciao mondo"),
        )
        assertEquals("com.google.android.apps.bard", AssistantSearchEngine.GEMINI.sharePackage)
        assertNull(AssistantSearchEngine.CHATGPT.sharePackage)
    }
}
