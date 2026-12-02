package echo.music.iad1tya.lansync

import java.util.concurrent.atomic.AtomicReference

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

internal suspend fun <T> sendHandoffAfterPause(
  pauseLocalPlayback: () -> Unit,
  send: suspend () -> T,
): T {
  // The receiver may start playback even when unpairing prevents its reply from arriving.
  pauseLocalPlayback()
  return send()
}
