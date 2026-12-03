package echo.music.iad1tya.lansync

import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class PeerRequestDelivery {
  private enum class State {
    PENDING,
    WRITING,
    CANCELLED,
  }

  private val state = AtomicReference(State.PENDING)

  val mayHaveReachedPeer: Boolean
    get() = state.get() == State.WRITING

  fun beginWrite(): Boolean = state.compareAndSet(State.PENDING, State.WRITING)

  // If cancellation wins this race, the interceptor cannot send the request after playback resumes.
  fun cancelBeforeWrite(): Boolean =
    state.compareAndSet(State.PENDING, State.CANCELLED) || state.get() == State.CANCELLED
}

@OptIn(DelicateCoroutinesApi::class)
internal fun CoroutineScope.launchAfterHandoffCleanup(
  context: CoroutineContext,
  previous: Job?,
  block: suspend () -> Unit,
): Job = launch(context, start = CoroutineStart.ATOMIC) {
  // Carry the cleanup wait through supersession, even if cancelled before this job starts.
  withContext(NonCancellable) { previous?.join() }
  ensureActive()
  block()
}

internal suspend fun <T> sendHandoffAfterPause(
  pauseLocalPlayback: () -> Unit,
  send: suspend () -> T,
): T {
  // The receiver may start playback even when unpairing prevents its reply from arriving.
  pauseLocalPlayback()
  return send()
}
