package ru.digitalpunk.lumi.library

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import ru.digitalpunk.lumi.data.library.ClearRange
import ru.digitalpunk.lumi.data.library.LibraryRepository
import ru.digitalpunk.lumi.data.library.isRecordable
import ru.digitalpunk.lumi.engine.HistorySink
import java.time.ZoneId

/**
 * Writes the engine's visits to the library. The engine calls it on the main thread, so events go into an unbounded
 * channel; one consumer keeps a visit before its title. Private tabs never call it (the engine gives them no `onVisited`).
 */
class HistoryRecorder(
    private val library: LibraryRepository,
    scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) : HistorySink {
    private sealed interface Event {
        data class Visit(val url: String, val at: Long) : Event
        data class Title(val url: String, val title: String) : Event
        data class Clear(val range: ClearRange, val zone: ZoneId, val at: Long, val result: CompletableDeferred<Boolean>) : Event
    }

    private val events = Channel<Event>(Channel.UNLIMITED)
    private val consumer = scope.launch(start = CoroutineStart.LAZY) {
        library.open()
        for (event in events) when (event) {
            is Event.Visit -> library.recordVisit(event.url, event.at)
            is Event.Title -> library.titleVisit(event.url, event.title)
            is Event.Clear -> event.result.complete(library.clearHistory(event.range, event.zone, event.at))
        }
    }.apply { invokeOnCompletion { events.cancel() } }

    /** Seeds Favorites, prunes old visits, then starts writing. A second call (a new activity) does nothing. */
    fun start() {
        consumer.start()
    }

    /** Both screens clear in visit order. Wait for the write, but never outlive a stopped consumer. */
    suspend fun clearHistory(range: ClearRange, zone: ZoneId): Boolean {
        val result = CompletableDeferred<Boolean>(consumer)
        if (!events.trySend(Event.Clear(range, zone, clock(), result)).isSuccess) return false
        start()
        return result.await()
    }

    override fun visited(url: String) {
        if (isRecordable(url)) events.trySend(Event.Visit(url, clock()))
    }

    override fun titled(url: String, title: String) {
        if (isRecordable(url)) events.trySend(Event.Title(url, title))
    }
}
