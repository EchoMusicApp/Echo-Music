package echo.music.iad1tya.db

import androidx.room.Room
import echo.music.iad1tya.db.entities.PlaylistEntity
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.db.entities.SongEntity
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class PlaylistMergeTest {
  private lateinit var database: InternalDatabase
  private lateinit var dao: DatabaseDao

  @Before
  fun setup() {
    database =
      Room.inMemoryDatabaseBuilder(
          RuntimeEnvironment.getApplication(),
          InternalDatabase::class.java,
        )
        .allowMainThreadQueries()
        .build()
    dao = database.dao
  }

  @After
  fun teardown() {
    database.close()
  }

  @Test
  fun mergeSongIdsPreservesOrderAndDeduplicatesByDefault() {
    val merged =
      PlaylistMergeUtils.mergeSongIds(
        listOf(
          listOf("s1", "s2", "s3"),
          listOf("s2", "s4", "s1"),
        ),
        skipDuplicates = true,
      )
    assertEquals(listOf("s1", "s2", "s3", "s4"), merged)
  }

  @Test
  fun mergeSongIdsKeepsDuplicatesWhenDisabled() {
    val merged =
      PlaylistMergeUtils.mergeSongIds(
        listOf(
          listOf("s1", "s2"),
          listOf("s2", "s3"),
        ),
        skipDuplicates = false,
      )
    assertEquals(listOf("s1", "s2", "s2", "s3"), merged)
  }

  @Test
  fun defaultMergedNameFormatsShortAndMultiPlaylistLists() {
    assertEquals(
      "Chill + Workout",
      PlaylistMergeUtils.defaultMergedName(listOf("Chill", "Workout")),
    )
    assertEquals(
      "Chill + Workout + 2 more",
      PlaylistMergeUtils.defaultMergedName(listOf("Chill", "Workout", "Focus", "Sleep")),
    )
    assertEquals("Merged Playlist", PlaylistMergeUtils.defaultMergedName(emptyList()))
  }

  @Test
  fun mergePlaylistsToNewCreatesThirdPlaylistWithoutMutatingSources() = runBlocking {
    dao.insert(SongEntity(id = "yt_1", title = "Track 1", isLocal = false))
    dao.insert(SongEntity(id = "yt_2", title = "Track 2", isLocal = false))
    dao.insert(SongEntity(id = "local_3", title = "Local Track", isLocal = true))

    val p1 = PlaylistEntity(id = "p1", name = "First", bookmarkedAt = LocalDateTime.now())
    val p2 = PlaylistEntity(id = "p2", name = "Second", bookmarkedAt = LocalDateTime.now())
    dao.insert(p1)
    dao.insert(p2)

    dao.insert(PlaylistSongMap(playlistId = p1.id, songId = "yt_1", position = 0))
    dao.insert(PlaylistSongMap(playlistId = p1.id, songId = "yt_2", position = 1))
    dao.insert(PlaylistSongMap(playlistId = p2.id, songId = "yt_2", position = 0))
    dao.insert(PlaylistSongMap(playlistId = p2.id, songId = "local_3", position = 1))

    val result =
      dao.mergePlaylistsToNew(
        sourcePlaylistIds = listOf(p1.id, p2.id),
        targetName = "First + Second",
        skipDuplicates = true,
      )

    assertEquals(listOf("yt_1", "yt_2", "local_3"), result.songIds)
    assertEquals(listOf("yt_1", "yt_2"), result.syncableSongIds)

    val mergedPlaylist = dao.getPlaylistById(result.playlistId)
    assertNotNull(mergedPlaylist)
    assertEquals("First + Second", mergedPlaylist!!.playlist.name)
    assertEquals(3, mergedPlaylist.songCount)
    assertTrue(mergedPlaylist.playlist.isEditable)
    assertNotNull(mergedPlaylist.playlist.bookmarkedAt)

    val mergedTracks = dao.playlistSongs(result.playlistId).first()
    assertEquals(listOf("yt_1", "yt_2", "local_3"), mergedTracks.map { it.map.songId })
    assertEquals(listOf(0, 1, 2), mergedTracks.map { it.map.position })

    // Source playlists remain untouched
    assertEquals(listOf("yt_1", "yt_2"), dao.playlistSongs(p1.id).first().map { it.map.songId })
    assertEquals(listOf("yt_2", "local_3"), dao.playlistSongs(p2.id).first().map { it.map.songId })
  }
}
