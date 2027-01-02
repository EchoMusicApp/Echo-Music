package echo.music.iad1tya.db

import androidx.room.Room
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.AlbumPage
import echo.music.iad1tya.db.entities.AlbumEntity
import echo.music.iad1tya.db.entities.SongEntity
import echo.music.iad1tya.models.toMediaMetadata
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class AlbumRefreshCustomCoverTest {
  private lateinit var database: InternalDatabase
  private lateinit var dao: DatabaseDao

  private val customCover = "file:///data/user/0/app/files/song_covers/song_1.123.webp"
  private val oldCover = "https://example.com/old.jpg"
  private val newCover = "https://example.com/new.jpg"
  private val songItem =
    SongItem(id = "song_1", title = "Song", artists = emptyList(), thumbnail = newCover)
  private val page =
    AlbumPage(
      album =
        AlbumItem(
          browseId = "album_1",
          playlistId = "playlist_1",
          title = "Album",
          artists = null,
          thumbnail = newCover,
        ),
      songs = listOf(songItem),
      otherVersions = emptyList(),
    )
  private val album = AlbumEntity(id = "album_1", title = "Album", songCount = 1, duration = 0)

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

  private fun insertSong(cover: String) =
    dao.insert(SongEntity(id = "song_1", title = "Song", thumbnailUrl = cover))

  private fun savedCover() = dao.getSongByIdBlocking("song_1")?.song?.thumbnailUrl

  @Test
  fun refreshingAlbum_keepsCustomCover() {
    dao.insert(album)
    insertSong(customCover)

    dao.update(album, page)

    assertEquals(customCover, savedCover())
  }

  @Test
  fun openingAlbumForTheFirstTime_keepsCustomCover() {
    insertSong(customCover)

    dao.insert(page)

    assertEquals(customCover, savedCover())
  }

  @Test
  fun refreshingAlbum_updatesOriginalCover() {
    dao.insert(album)
    insertSong(oldCover)

    dao.update(album, page)

    assertEquals(newCover, savedCover())
  }

  @Test
  fun refetchingSong_restoresOriginalCover() {
    insertSong(customCover)

    dao.update(dao.getSongByIdBlocking("song_1")!!, songItem.toMediaMetadata())

    assertEquals(newCover, savedCover())
  }
}
