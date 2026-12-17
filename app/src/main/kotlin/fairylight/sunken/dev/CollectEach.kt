package fairylight.sunken.dev

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

/**
 * Collects every value, also after [action] failed for one: the failure goes to [onFailure] and
 * the next value is handled as usual. Cancellation still ends the collection.
 */
internal suspend fun <T> Flow<T>.collectEach(onFailure: (Exception) -> Unit, action: suspend (T) -> Unit) {
    collect { value ->
        try {
            action(value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onFailure(e)
        }
    }
}
