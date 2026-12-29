package echo.music.iad1tya.utils

import com.music.echo.utils.PlaylistSyncMerge
import com.music.echo.utils.PlaylistSyncMerge.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistSyncMergeTest {
  private fun remote(vararg ids: String) = ids.map { Entry(it, fromRemote = true) }

  @Test
  fun `identical lists need no write`() {
    assertNull(PlaylistSyncMerge.plan(remote("a", "b", "c"), listOf("a", "b", "c")))
  }

  @Test
  fun `a different remote order alone does not reshuffle the playlist`() {
    assertNull(PlaylistSyncMerge.plan(remote("c", "a", "b"), listOf("a", "b", "c")))
  }

  @Test
  fun `a song removed on YouTube is dropped`() {
    assertEquals(
      listOf("a", "c"),
      PlaylistSyncMerge.plan(remote("a", "b", "c"), listOf("a", "c")),
    )
  }

  @Test
  fun `a new remote song lands after the song it follows`() {
    assertEquals(
      listOf("a", "b", "x", "c"),
      PlaylistSyncMerge.plan(remote("a", "b", "c"), listOf("a", "b", "x", "c")),
    )
  }

  @Test
  fun `a new song at the head of the remote list goes first`() {
    assertEquals(
      listOf("x", "a", "b"),
      PlaylistSyncMerge.plan(remote("a", "b"), listOf("x", "a", "b")),
    )
  }

  @Test
  fun `a song added in the app needs no write when it already sits where it belongs`() {
    val local = remote("a", "b") + Entry("mine", fromRemote = false)
    assertNull(PlaylistSyncMerge.plan(local, listOf("a", "b")))
  }

  @Test
  fun `a song added in the app survives a remote removal next to it`() {
    val local = remote("a") + Entry("mine", fromRemote = false) + remote("b")
    assertEquals(listOf("a", "mine"), PlaylistSyncMerge.plan(local, listOf("a")))
  }

  @Test
  fun `an empty remote list never wipes the playlist`() {
    assertNull(PlaylistSyncMerge.plan(remote("a", "b"), emptyList()))
  }

  @Test
  fun `duplicate local rows collapse to one`() {
    assertEquals(
      listOf("a", "b"),
      PlaylistSyncMerge.plan(remote("a", "a", "b"), listOf("a", "b")),
    )
  }

  @Test
  fun `a song added in the app and also present remotely is not duplicated`() {
    val local = remote("a") + Entry("b", fromRemote = false)
    assertNull(PlaylistSyncMerge.plan(local, listOf("a", "b")))
  }

  @Test
  fun `a song added twice in the app keeps both copies`() {
    val local = remote("a") + Entry("mine", fromRemote = false) + Entry("mine", fromRemote = false)
    assertNull(PlaylistSyncMerge.plan(local, listOf("a")))
  }

  @Test
  fun `a duplicate in the remote list is kept as a duplicate`() {
    assertEquals(
      listOf("a", "a"),
      PlaylistSyncMerge.plan(remote("a"), listOf("a", "a")),
    )
  }

  @Test
  fun `a second remote copy of the same song is dropped when the remote list has one`() {
    assertEquals(
      listOf("a"),
      PlaylistSyncMerge.plan(remote("a", "a"), listOf("a")),
    )
  }

  @Test
  fun `an incomplete fetch removes nothing`() {
    assertNull(PlaylistSyncMerge.plan(remote("a", "b", "c"), listOf("a", "c"), dropMissing = false))
  }

  @Test
  fun `an incomplete fetch keeps a song it did not return while adding the ones it did`() {
    assertEquals(
      listOf("a", "c", "b"),
      PlaylistSyncMerge.plan(remote("a", "b"), listOf("a", "c"), dropMissing = false),
    )
  }

  @Test
  fun `an incomplete fetch still adds what it did return`() {
    val local = remote("a")
    assertEquals(
      listOf("a", "b"),
      PlaylistSyncMerge.plan(local, listOf("a", "b"), dropMissing = false),
    )
  }

  @Test
  fun `each copy of a song gets its own token`() {
    assertEquals(
      listOf("t1", "t2"),
      PlaylistSyncMerge.assignTokens(
        order = listOf("a", "a"),
        remoteIds = listOf("a", "a"),
        remoteTokens = listOf("t1", "t2"),
        localTokens = emptyMap(),
      ),
    )
  }

  @Test
  fun `a row the fetch did not return keeps the token it had`() {
    assertEquals(
      listOf("r1", "old"),
      PlaylistSyncMerge.assignTokens(
        order = listOf("a", "b"),
        remoteIds = listOf("a"),
        remoteTokens = listOf("r1"),
        localTokens = mapOf("b" to listOf("old")),
      ),
    )
  }

  @Test
  fun `a song added in the app has no token`() {
    assertEquals(
      listOf(null, "r1"),
      PlaylistSyncMerge.assignTokens(
        order = listOf("mine", "a"),
        remoteIds = listOf("a"),
        remoteTokens = listOf("r1"),
        localTokens = mapOf("mine" to listOf(null)),
      ),
    )
  }
}
