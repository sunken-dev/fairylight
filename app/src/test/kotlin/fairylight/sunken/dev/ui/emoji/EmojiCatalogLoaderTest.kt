package fairylight.sunken.dev.ui.emoji

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EmojiCatalogLoaderTest {
    private val catalog = EmojiCatalog(emptyList())
    private var reads = 0

    private fun kotlinx.coroutines.test.TestScope.loader() = EmojiCatalogLoader(backgroundScope) {
        reads++
        delay(100)
        catalog
    }

    @Test
    fun a_read_whose_caller_stops_waiting_still_finishes_and_happens_once() = runTest {
        val loader = loader()
        val first = launch { loader.load() }
        delay(10)
        first.cancel()

        val second = loader.load()

        assertSame(catalog, second)
        assertEquals(1, reads)
    }

    @Test
    fun preloading_reads_before_anyone_asks_and_keeps_it_at_hand() = runTest {
        val loader = loader()
        val before = loader.cached

        loader.preload()
        advanceTimeBy(200)
        runCurrent()

        assertNull(before)
        assertSame(catalog, loader.cached)
        assertEquals(1, reads)
    }
}
