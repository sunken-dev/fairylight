package fairylight.sunken.dev

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CollectEachTest {
    @Test
    fun a_value_that_fails_is_reported_and_the_next_values_are_still_handled() = runTest {
        val handled = mutableListOf<Int>()
        val failures = mutableListOf<String?>()

        flowOf(1, 2, 3).collectEach(onFailure = { failures += it.message }) { value ->
            if (value == 2) throw IllegalStateException("broken 2")
            handled += value
        }

        assertEquals(listOf(1, 3), handled)
        assertEquals(listOf("broken 2"), failures)
    }

    @Test
    fun cancellation_still_ends_the_collection() {
        val failures = mutableListOf<Exception>()

        assertThrows(CancellationException::class.java) {
            kotlinx.coroutines.runBlocking {
                flowOf(1, 2).collectEach(onFailure = { failures += it }) { throw CancellationException("stop") }
            }
        }

        assertEquals(emptyList<Exception>(), failures)
    }
}
