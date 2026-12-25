package echo.music.iad1tya.db

import androidx.room.Room
import echo.music.iad1tya.db.entities.PlaylistEntity
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.db.entities.SongEntity
import echo.music.iad1tya.models.MediaMetadata
import java.time.LocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * A song a download saved before its metadata was known ("Unknown 0:00", no artists) is filled in
 * when the song is saved again or its playlist is synced, without losing what the row already had.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class MetadataRepairTest {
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

  private fun metadata(id: String, title: String = "Real title $id") =
    MediaMetadata(
      id = id,
      title = title,
      artists = listOf(MediaMetadata.Artist(id = "UC_$id", name = "Artist $id")),
      duration = 215,
      thumbnailUrl = "https://example.com/$id.jpg",
      album = MediaMetadata.Album(id = "MPRE_$id", title = "Album $id"),
    )

  /** The row a download writes before the song's metadata is known. */
  private fun placeholder(id: String) =
    SongEntity(id = id, title = SongEntity.PLACEHOLDER_TITLE, duration = 0)

  private fun song(id: String) = checkNotNull(dao.getSongByIdBlocking(id))

  @Test
  fun savingAPlaceholderAgainFillsInItsMetadata() {
    dao.insert(placeholder("v1"))

    dao.insert(metadata("v1"))

    val repaired = song("v1")
    assertEquals("Real title v1", repaired.song.title)
    assertEquals(215, repaired.song.duration)
    assertEquals("https://example.com/v1.jpg", repaired.song.thumbnailUrl)
    assertEquals("MPRE_v1", repaired.song.albumId)
    assertEquals("Album v1", repaired.song.albumName)
    assertEquals(listOf("Artist v1"), repaired.artists.map { it.name })
    assertFalse(repaired.isMissingMetadata)
  }

  @Test
  fun repairKeepsLikesLibraryAndDownloadState() {
    val likedAt = LocalDateTime.of(2026, 12, 1, 10, 0)
    val downloadedAt = LocalDateTime.of(2026, 12, 2, 11, 30)
    dao.insert(
      placeholder("v1")
        .copy(
          liked = true,
          likedDate = likedAt,
          inLibrary = likedAt,
          dateDownload = downloadedAt,
          isDownloaded = true,
        )
    )

    // The fetched metadata knows nothing of the like, the library or the download.
    dao.insert(metadata("v1"))

    val repaired = song("v1").song
    assertEquals("Real title v1", repaired.title)
    assertTrue(repaired.liked)
    assertEquals(likedAt, repaired.likedDate)
    assertEquals(likedAt, repaired.inLibrary)
    assertTrue(repaired.isDownloaded)
    assertEquals(downloadedAt, repaired.dateDownload)
  }

  @Test
  fun anEditedTitleStaysWhileTheRestIsFilledIn() {
    dao.insert(SongEntity(id = "v1", title = "My own title", duration = 0))

    dao.insert(metadata("v1"))

    val repaired = song("v1")
    assertEquals("My own title", repaired.song.title)
    assertEquals(215, repaired.song.duration)
    assertEquals(listOf("Artist v1"), repaired.artists.map { it.name })
  }

  @Test
  fun aCompleteSongIsLeftAlone() {
    dao.insert(metadata("v1", title = "Original"))
    val before = song("v1")

    val changed =
      dao.fillMissingMetadata(
        listOf(metadata("v1", title = "Other").copy(duration = 999, thumbnailUrl = "other"))
      )

    assertFalse(changed)
    assertEquals(before.song, song("v1").song)
    assertEquals(before.artists, song("v1").artists)
  }

  @Test
  fun aLocalSongIsNeverRepaired() {
    dao.insert(placeholder("local").copy(isLocal = true))

    assertFalse(dao.fillMissingMetadata(listOf(metadata("local"))))
    assertEquals(SongEntity.PLACEHOLDER_TITLE, song("local").song.title)
  }

  @Test
  fun playlistSyncRepairsPlaceholdersWhenTheOrderIsUnchanged() {
    dao.insert(PlaylistEntity(id = "PL1", name = "Synced", browseId = "VLPL1"))
    dao.insert(placeholder("a"))
    dao.insert(metadata("b", title = "Complete b"))
    dao.insert(placeholder("c"))
    listOf("a", "b", "c").forEachIndexed { position, id ->
      dao.insert(PlaylistSongMap(playlistId = "PL1", songId = id, position = position))
    }
    val orderBefore = dao.playlistSongMaps("PL1", 0)

    // The remote playlist comes back in the same order, so the sync rewrites no playlist rows.
    val fetched = listOf(metadata("a"), metadata("b", title = "Remote b"), metadata("c"))
    assertTrue(dao.fillMissingMetadata(fetched))

    assertEquals("Real title a", song("a").song.title)
    assertEquals("Complete b", song("b").song.title)
    assertEquals("Real title c", song("c").song.title)
    assertEquals(listOf("Artist c"), song("c").artists.map { it.name })
    assertEquals(orderBefore, dao.playlistSongMaps("PL1", 0))
    // Nothing is left to fill in, so the next sync writes nothing.
    assertFalse(dao.fillMissingMetadata(fetched))
  }

  @Test
  fun playlistSyncRepairsEveryBatchOfALargePlaylist() {
    val ids = (0 until 950).map { "v$it" }
    ids.forEach { dao.insert(placeholder(it)) }

    assertTrue(dao.fillMissingMetadata(ids.map { metadata(it) }))

    assertTrue(ids.none { song(it).isMissingMetadata })
  }
}
