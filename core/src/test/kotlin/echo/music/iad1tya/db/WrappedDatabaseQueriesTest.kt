package echo.music.iad1tya.db

import androidx.room.Room
import echo.music.iad1tya.db.entities.ArtistEntity
import echo.music.iad1tya.db.entities.Event
import echo.music.iad1tya.db.entities.PlaylistEntity
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.db.entities.SongArtistMap
import echo.music.iad1tya.db.entities.SongEntity
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class WrappedDatabaseQueriesTest {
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

  private fun ts(year: Int, month: Int, day: Int, hour: Int = 12): Long =
    LocalDateTime.of(year, month, day, hour, 0, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

  private fun dt(year: Int, month: Int, day: Int, hour: Int = 12): LocalDateTime =
    LocalDateTime.ofInstant(Instant.ofEpochMilli(ts(year, month, day, hour)), ZoneOffset.UTC)

  @Test
  fun emptyDatabaseReturnsEmptyWrappedQueriesWithoutCrashing() = runBlocking {
    assertNull(dao.firstSongEventInRange(0L, Long.MAX_VALUE).first())
    assertTrue(dao.eventsInRange(0L, Long.MAX_VALUE).first().isEmpty())
    assertTrue(dao.mostPlayedArtistStatsInRange(0L, Long.MAX_VALUE, 10).first().isEmpty())
    assertTrue(dao.mostPlayedPlaylistsInRange(0L, Long.MAX_VALUE, 10).first().isEmpty())
    assertEquals(0, dao.countFirstPlayedArtistsInRange(0L, Long.MAX_VALUE).first())
    assertTrue(dao.allPlaylistsWithStats(10).first().isEmpty())
    assertTrue(dao.yearlyListeningEvolution().first().isEmpty())
  }

  @Test
  fun wrappedQueriesReturnFirstTrackArtistsPlaylistsAndYearlyEvolution() = runBlocking {
    dao.insert(SongEntity(id = "s1", title = "Opening Track", year = 2016, thumbnailUrl = "u1"))
    dao.insert(SongEntity(id = "s2", title = "Anthem", year = 2022, thumbnailUrl = "u2"))
    dao.insert(ArtistEntity(id = "UC1", name = "Artist One"))
    dao.insert(ArtistEntity(id = "UC2", name = "Artist Two"))
    dao.insert(SongArtistMap(songId = "s1", artistId = "UC1", position = 0))
    dao.insert(SongArtistMap(songId = "s2", artistId = "UC1", position = 0))
    dao.insert(SongArtistMap(songId = "s2", artistId = "UC2", position = 1))

    dao.insert(PlaylistEntity(id = "LP1", name = "Late Drives", isLocal = true))
    dao.insert(PlaylistSongMap(playlistId = "LP1", songId = "s1", position = 0))
    dao.insert(PlaylistSongMap(playlistId = "LP1", songId = "s2", position = 1))
    // Duplicate position for s1 in the same playlist must keep songCount=3 without double-counting
    // plays
    dao.insert(PlaylistSongMap(playlistId = "LP1", songId = "s1", position = 2))

    // 2025 event
    dao.insert(Event(songId = "s2", timestamp = dt(2025, 11, 20), playTime = 120_000L))
    // 2026 events
    dao.insert(Event(songId = "s1", timestamp = dt(2026, 1, 2, 23), playTime = 180_000L))
    dao.insert(Event(songId = "s2", timestamp = dt(2026, 3, 14, 15), playTime = 240_000L))

    val start2026 = ts(2026, 1, 1, 0)
    val end2026 = ts(2026, 12, 31, 23)

    val first2026 = dao.firstSongEventInRange(start2026, end2026).first()
    assertNotNull(first2026)
    assertEquals("s1", first2026!!.song.id)

    val spans2026 = dao.songPlaySpansInRange(listOf("s1", "s2"), start2026, end2026)
    assertEquals(2, spans2026.size)
    val lifeSpans = dao.lifetimeSongPlaySpans(listOf("s2"))
    assertEquals(1, lifeSpans.size)
    assertEquals(ts(2025, 11, 20), lifeSpans.first().firstPlayedAt)

    val artistStats = dao.mostPlayedArtistStatsInRange(start2026, end2026, 10).first()
    assertEquals(2, artistStats.size)
    assertEquals("UC1", artistStats.first().artistId)
    assertEquals(420_000L, artistStats.first().totalPlayTimeMs)
    assertEquals(2, artistStats.first().uniqueSongsPlayed)

    // Both artists were first played in 2025, so new-artist discovery count in 2026 is 0; add s3
    // for UC3
    dao.insert(SongEntity(id = "s3", title = "Fresh Discovery", year = 2026))
    dao.insert(ArtistEntity(id = "UC3", name = "Newcomer"))
    dao.insert(SongArtistMap(songId = "s3", artistId = "UC3", position = 0))
    dao.insert(Event(songId = "s3", timestamp = dt(2026, 4, 1, 12), playTime = 90_000L))
    assertEquals(1, dao.countFirstPlayedArtistsInRange(start2026, end2026).first())

    val playlistStats = dao.mostPlayedPlaylistsInRange(start2026, end2026, 10).first()
    assertEquals(1, playlistStats.size)
    assertEquals("LP1", playlistStats.first().playlistId)
    assertEquals(3, playlistStats.first().songCount)
    assertEquals(2, playlistStats.first().songsPlayed)
    assertEquals(2, playlistStats.first().playCount)
    assertEquals(420_000L, playlistStats.first().totalPlayTimeMs)

    val yearly = dao.yearlyListeningEvolution().first()
    assertEquals(listOf(2025, 2026), yearly.map { it.year })
    assertEquals(120_000L, yearly[0].totalPlayTimeMs)
    assertEquals(510_000L, yearly[1].totalPlayTimeMs)
    assertEquals(3, yearly[1].uniqueArtists)
  }

  @Test
  fun updateSongYearIfMissingOnlyFillsNullOrNonPositiveYears() = runBlocking {
    dao.insert(SongEntity(id = "nullYear", title = "No Year", year = null))
    dao.insert(SongEntity(id = "knownYear", title = "Known", year = 2008))

    dao.updateSongYearIfMissing("nullYear", 2014)
    dao.updateSongYearIfMissing("knownYear", 2020)

    assertEquals(2014, dao.getSongById("nullYear")?.song?.year)
    assertEquals(2008, dao.getSongById("knownYear")?.song?.year)
  }
}
