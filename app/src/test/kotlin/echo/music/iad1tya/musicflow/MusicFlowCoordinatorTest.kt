package echo.music.iad1tya.musicflow

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MusicFlowCoordinatorTest {
  private fun item(id: String) =
    MusicFlowItem(
      song =
        SongItem(
          id = id,
          title = "Song $id",
          artists = listOf(Artist(name = "Artist $id", id = null)),
          duration = 180,
          thumbnail = "https://example.com/$id.jpg",
        ),
      source = MusicFlowSource.NOW_PLAYING,
    )

  private class FakeSource(private val initial: List<MusicFlowItem>) : MusicFlowFeedSource {
    override suspend fun signals(): MusicFlowSignals =
      MusicFlowSignals(MusicFlowCandidateFilter(), emptySet())

    override fun open(nowPlaying: SongItem?): MusicFlowCursor =
      object : MusicFlowCursor {
        override val hasMore: Boolean = false

        override suspend fun next(): List<MusicFlowItem> = emptyList()
      }

    override suspend fun offlineCandidates(): List<MusicFlowItem> = initial
  }

  private class FakePlayer(
    var activeId: String? = null,
    var queueIds: List<String> = emptyList(),
    var ownedHandle: Any? = null,
    var block: TakeoverBlock? = null,
  ) : MusicFlowPlayer {
    var seekCalls = 0
    var startQueueCalls = 0

    override fun currentMediaId(): String? = activeId

    override fun queueMediaIds(): List<String> = queueIds

    override fun ownsQueue(handle: Any): Boolean = handle === ownedHandle

    override fun isAnyFlowQueueActive(): Boolean = ownedHandle != null

    override fun takeoverBlock(): TakeoverBlock? = block

    override fun seekTo(queueIndex: Int, playWhenReady: Boolean) {
      seekCalls++
      activeId = queueIds.getOrNull(queueIndex)
    }

    override fun startQueue(
      items: List<MusicFlowItem>,
      startIndex: Int,
      playWhenReady: Boolean,
    ): Any {
      startQueueCalls++
      val handle = Any()
      ownedHandle = handle
      queueIds = items.map { it.songId }
      activeId = items.getOrNull(startIndex)?.songId
      return handle
    }

    override fun append(handle: Any, items: List<MusicFlowItem>) {}

    override fun setPauseAtEnd(handle: Any, pause: Boolean) {}

    override fun snapshot(): Any? = null

    override fun restore(snapshot: Any, playWhenReady: Boolean) {}

    override fun isPlaying(): Boolean = true
  }

  @Test
  fun selectReturnsBlockedEchoConnectEvenWhenPriorQueueStillOwned() = runBlocking {
    val songA = item("track-a")
    val session = MusicFlowSession(FakeSource(listOf(songA)))
    session.start(songA)
    val existingHandle = Any()
    session.queueHandle = existingHandle
    val fakePlayer =
      FakePlayer(
        activeId = "track-b",
        queueIds = listOf("track-a"),
        ownedHandle = existingHandle,
        block = TakeoverBlock.ECHO_CONNECT,
      )
    val coordinator = MusicFlowCoordinator(session, fakePlayer)

    val status =
      coordinator.select(
        requestId = coordinator.nextRequestId(),
        songId = "track-a",
        playWhenReady = true,
        autoNext = false,
      )

    assertEquals(MusicFlowPlaybackStatus.Blocked(TakeoverBlock.ECHO_CONNECT), status)
    assertEquals(0, fakePlayer.seekCalls)
    assertEquals(0, fakePlayer.startQueueCalls)
  }

  @Test
  fun selectStartsQueueWhenUnblockedAndReturnsSyncedWhenMatching() = runBlocking {
    val songB = item("track-b")
    val session = MusicFlowSession(FakeSource(emptyList()))
    session.start(songB)
    val fakePlayer = FakePlayer(activeId = "track-a", block = null)
    val coordinator = MusicFlowCoordinator(session, fakePlayer)

    val status =
      coordinator.select(
        requestId = coordinator.nextRequestId(),
        songId = "track-b",
        playWhenReady = true,
        autoNext = false,
      )

    assertEquals(MusicFlowPlaybackStatus.Switching, status)
    assertEquals(1, fakePlayer.startQueueCalls)
    assertFalse(coordinator.currentBlock() != null)
  }
}
