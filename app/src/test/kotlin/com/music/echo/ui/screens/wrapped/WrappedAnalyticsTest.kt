package com.music.echo.ui.screens.wrapped

import echo.music.iad1tya.db.entities.AlbumEntity
import echo.music.iad1tya.db.entities.ArtistEntity
import echo.music.iad1tya.db.entities.Event
import echo.music.iad1tya.db.entities.EventWithSong
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.db.entities.Song
import echo.music.iad1tya.db.entities.SongEntity
import echo.music.iad1tya.utils.EpisodeProgress
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WrappedAnalyticsTest {

  private fun fakeSong(
    id: String,
    title: String,
    artistName: String,
    year: Int? = null,
    albumTitle: String? = null,
    albumId: String? = null,
  ): Song =
    Song(
      song =
        SongEntity(id = id, title = title, year = year, albumId = albumId, albumName = albumTitle),
      artists = listOf(ArtistEntity(id = "UC_$artistName", name = artistName)),
      album =
        albumId?.let {
          AlbumEntity(
            id = it,
            title = albumTitle ?: "Album",
            year = year,
            songCount = 5,
            duration = 600,
          )
        },
    )

  @Test
  fun listeningAgeWeightsReleaseYearsAndClampsBounds() {
    val recentSignals =
      listOf(
        TrackReleaseSignal("Future Pop", "Artist A", 2024, playTimeMs = 600_000L),
        TrackReleaseSignal("Vintage Hit", "Artist B", 1985, playTimeMs = 60_000L),
      )
    val youngResult =
      WrappedAnalytics.computeListeningAge(
        tracks = recentSignals,
        referenceYear = 2026,
      )
    assertFalse(youngResult.isEstimatedFromFallback)
    assertTrue("Heavy 2024 rotation should produce young listening age", youngResult.age in 18..28)
    assertEquals("2020s", youngResult.eraLabel)
    assertTrue(youngResult.decadeBreakdown.isNotEmpty())

    val classicSignals =
      listOf(
        TrackReleaseSignal("Grunge Anthem", "Band C", 1993, playTimeMs = 900_000L),
        TrackReleaseSignal("Nineties Gold", "Band D", 1995, playTimeMs = 600_000L),
      )
    val classicResult =
      WrappedAnalytics.computeListeningAge(
        tracks = classicSignals,
        referenceYear = 2026,
      )
    assertEquals("1990s", classicResult.eraLabel)
    assertTrue("90s heavy listener age should reflect 1990s era (~50)", classicResult.age in 45..56)
  }

  @Test
  fun listeningAgeFallsBackGracefullyWhenReleaseYearsMissing() {
    val result =
      WrappedAnalytics.computeListeningAge(
        tracks = listOf(TrackReleaseSignal("Unknown Year", "Indie Act", null, 300_000L)),
        referenceYear = 2026,
        previousAge = 24,
        previousYearLabel = "2025",
        fallbackGenres = listOf("80s Synthwave"),
      )
    assertTrue(result.isEstimatedFromFallback)
    assertEquals(0, result.tracksWithYearCount)
    assertEquals("1980s", result.eraLabel)
    assertEquals(24, result.previousAge)
    assertNotNull(result.ageDelta)
  }

  @Test
  fun evaluateListeningAgeGuessClassifiesOlderSameYoungerCorrectly() {
    val olderEval =
      WrappedAnalytics.evaluateListeningAgeGuess(
        guess = ListeningAgeGuess.OLDER,
        actualAge = 34,
        previousAge = 26,
        currentPeriodLabel = "2026",
        previousPeriodLabel = "2023",
      )
    assertTrue(olderEval.isCorrect)
    assertEquals(ListeningAgeGuess.OLDER, olderEval.actualDirection)
    assertTrue(olderEval.detail.contains("2023: 26"))
    assertTrue(olderEval.detail.contains("2026: 34"))

    val sameEval =
      WrappedAnalytics.evaluateListeningAgeGuess(
        guess = ListeningAgeGuess.SAME,
        actualAge = 27,
        previousAge = 26,
      )
    assertTrue(sameEval.isCorrect)
    assertEquals(ListeningAgeGuess.SAME, sameEval.actualDirection)

    val missedEval =
      WrappedAnalytics.evaluateListeningAgeGuess(
        guess = ListeningAgeGuess.YOUNGER,
        actualAge = 35,
        previousAge = 24,
      )
    assertFalse(missedEval.isCorrect)
    assertEquals(ListeningAgeGuess.OLDER, missedEval.actualDirection)
  }

  @Test
  fun assignSoundStatusSelectsAllSixStatusesDeterministically() {
    val nightHabit =
      ListeningHabitMetrics(
        totalMinutes = 1200,
        totalPlays = 300,
        uniqueSongsCount = 120,
        uniqueArtistsCount = 30,
        uniqueAlbumsCount = 10,
        totalGenresCount = 5,
        activeDaysCount = 40,
        longestStreakDays = 4,
        peakHour = 23,
        nightShare = 0.72f,
        morningShare = 0.05f,
        topArtistShare = 0.12f,
        top3SongsShare = 0.10f,
        newArtistsCount = 8,
        skipRatio = 0.1f,
        podcastMinutes = 0,
      )
    assertEquals(
      SoundStatusType.NIGHT_FREQUENCY,
      WrappedAnalytics.assignSoundStatus(nightHabit).type,
    )

    val crateDiggerHabit =
      nightHabit.copy(
        peakHour = 14,
        nightShare = 0.08f,
        uniqueSongsCount = 90,
        uniqueArtistsCount = 80,
        totalGenresCount = 11,
        newArtistsCount = 24,
      )
    assertEquals(
      SoundStatusType.DEEP_CRATE_DIGGER,
      WrappedAnalytics.assignSoundStatus(crateDiggerHabit).type,
    )

    val looperHabit =
      nightHabit.copy(
        peakHour = 15,
        nightShare = 0.1f,
        uniqueSongsCount = 15,
        uniqueArtistsCount = 4,
        totalGenresCount = 2,
        totalPlays = 210,
        top3SongsShare = 0.65f,
        newArtistsCount = 1,
        topArtistShare = 0.15f,
      )
    assertEquals(
      SoundStatusType.INFINITE_LOOPER,
      WrappedAnalytics.assignSoundStatus(looperHabit).type,
    )

    val daybreakHabit =
      nightHabit.copy(
        peakHour = 7,
        nightShare = 0.05f,
        morningShare = 0.68f,
        longestStreakDays = 21,
        uniqueArtistsCount = 12,
        totalGenresCount = 3,
        newArtistsCount = 2,
      )
    assertEquals(
      SoundStatusType.DAYBREAK_VOYAGER,
      WrappedAnalytics.assignSoundStatus(daybreakHabit).type,
    )

    val storyHabit =
      nightHabit.copy(
        peakHour = 16,
        nightShare = 0.05f,
        morningShare = 0.05f,
        uniqueAlbumsCount = 25,
        uniqueArtistsCount = 10,
        totalGenresCount = 2,
        newArtistsCount = 1,
        podcastMinutes = 240,
      )
    assertEquals(SoundStatusType.STORY_SEEKER, WrappedAnalytics.assignSoundStatus(storyHabit).type)

    val mainstageHabit =
      nightHabit.copy(
        peakHour = 19,
        nightShare = 0.05f,
        morningShare = 0.05f,
        uniqueArtistsCount = 8,
        totalGenresCount = 2,
        newArtistsCount = 1,
        topArtistShare = 0.72f,
        top3SongsShare = 0.05f,
        totalPlays = 50,
        uniqueSongsCount = 40,
      )
    assertEquals(
      SoundStatusType.MAINSTAGE_DEVOTEE,
      WrappedAnalytics.assignSoundStatus(mainstageHabit).type,
    )
  }

  @Test
  fun resolveGenresFiltersNoiseAndPicksTopMatchingSampleTrack() {
    val s1 = fakeSong("s1", "Midnight Lofi Study Beats", "Chillwave Artist")
    val s2 = fakeSong("s2", "Electric Neon Horizon", "Synth Artist")
    val (total, top5) =
      WrappedAnalytics.resolveGenres(
        songsWithTime = listOf(s1 to 900_000L, s2 to 300_000L),
        fetchedTagsByArtist = mapOf("chillwave artist" to listOf("seen live", "lofi", "awesome")),
        profileGenres = listOf("indie"),
      )
    assertTrue(total >= 2)
    assertTrue(top5.none { it.name.equals("seen live", ignoreCase = true) })
    val lofiItem = top5.first { it.name == "Lo-Fi Chill" }
    assertEquals("s1", lofiItem.sampleSong?.id)
  }

  @Test
  fun resolveGenresWeightsSongOncePerCanonicalGenreAndLeavesUnmatchedProfileSampleNull() {
    val rockSong = fakeSong("rock1", "Guitar Stadium Riff", "Rock Act")
    val lofiSong = fakeSong("lofi1", "Late Night Lofi Beats", "Lo-Fi Maker")
    val (_, top5) =
      WrappedAnalytics.resolveGenres(
        songsWithTime = listOf(rockSong to 600_000L, lofiSong to 600_000L),
        fetchedTagsByArtist = mapOf("lo-fi maker" to listOf("lofi", "lo-fi", "chillhop")),
        profileGenres = listOf("jazz"),
      )
    val lofi = top5.first { it.name == "Lo-Fi Chill" }
    val rock = top5.first { it.name == "Rock" }
    assertEquals("lofi1", lofi.sampleSong?.id)
    assertEquals(lofi.sharePercent, rock.sharePercent)
    val jazz = top5.firstOrNull { it.name == "Jazz" }
    if (jazz != null) {
      assertNull(
        "Profile genre with no matching local song should trigger remote search",
        jazz.sampleSong,
      )
    }
  }

  @Test
  fun buildMonthlyReceiptsDeduplicatesRepeatedPlaylistPositions() {
    val song = fakeSong("s1", "Anthem", "Art")
    val event =
      EventWithSong(
        Event(songId = "s1", timestamp = LocalDateTime.of(2026, 5, 4, 21, 0), playTime = 180_000),
        song,
      )
    val receipts =
      WrappedAnalytics.buildMonthlyReceipts(
        events = listOf(event),
        playlistSongMaps =
          listOf(
            PlaylistSongMap(playlistId = "pl1", songId = "s1", position = 0),
            PlaylistSongMap(playlistId = "pl1", songId = "s1", position = 1),
          ),
        playlistNamesById = mapOf("pl1" to ("Focus Mix" to null)),
        podcastEpisodes = emptyList(),
        targetYear = 2026,
      )
    val plRow = receipts.itemsFor(ReceiptCategory.PLAYLISTS).single()
    assertEquals(3L, plRow.minutesListened)
    assertTrue(plRow.secondaryLabel.startsWith("1 playlist-track"))
  }

  @Test
  fun circadianSummaryComputesLongestStreakPeakHourAndMonth() {
    val s1 = fakeSong("s1", "Song 1", "A")
    val events =
      listOf(
        EventWithSong(
          Event(songId = "s1", timestamp = LocalDateTime.of(2026, 7, 1, 23, 0), playTime = 120_000),
          s1,
        ),
        EventWithSong(
          Event(
            songId = "s1",
            timestamp = LocalDateTime.of(2026, 7, 2, 23, 15),
            playTime = 120_000,
          ),
          s1,
        ),
        EventWithSong(
          Event(
            songId = "s1",
            timestamp = LocalDateTime.of(2026, 7, 3, 22, 30),
            playTime = 120_000,
          ),
          s1,
        ),
        EventWithSong(
          Event(songId = "s1", timestamp = LocalDateTime.of(2026, 7, 10, 9, 0), playTime = 60_000),
          s1,
        ),
      )
    val summary = WrappedAnalytics.computeCircadianSummary(events)
    assertEquals(4, summary.activeDaysCount)
    assertEquals(3, summary.longestStreakDays)
    assertEquals(23, summary.peakHour)
    assertEquals("July", summary.peakMonthLabel)
    assertTrue(summary.nightShare > 0.7f)
  }

  @Test
  fun buildMonthlyReceiptsPopulatesAllFiveCategoriesWithoutCrashingOnEmpty() {
    val empty =
      WrappedAnalytics.buildMonthlyReceipts(
        events = emptyList(),
        playlistSongMaps = emptyList(),
        playlistNamesById = emptyMap(),
        podcastEpisodes = emptyList(),
        targetYear = 2026,
      )
    ReceiptCategory.entries.forEach { cat ->
      assertTrue(empty.itemsFor(cat).isEmpty())
    }

    val song = fakeSong("s1", "Summer Anthem", "Art One", albumId = "al1", albumTitle = "Sun LP")
    val event =
      EventWithSong(
        Event(songId = "s1", timestamp = LocalDateTime.of(2026, 6, 15, 20, 0), playTime = 300_000),
        song,
      )
    val podMillis = LocalDateTime.of(2026, 6, 18, 10, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    val receipts =
      WrappedAnalytics.buildMonthlyReceipts(
        events = listOf(event),
        playlistSongMaps = listOf(PlaylistSongMap(playlistId = "pl1", songId = "s1", position = 0)),
        playlistNamesById = mapOf("pl1" to ("Roadtrip" to null)),
        podcastEpisodes =
          listOf(
            EpisodeProgress(
              id = "ep1",
              positionMs = 1_200_000L,
              durationMs = 1_800_000L,
              finished = false,
              updatedAt = podMillis,
              title = "Pilot Episode",
              show = "Tech Echo Show",
              showBrowseId = "MPSP1",
              thumbnailUrl = null,
            ),
          ),
        targetYear = 2026,
      )
    assertEquals(1, receipts.itemsFor(ReceiptCategory.SONGS).size)
    assertEquals("Summer Anthem", receipts.itemsFor(ReceiptCategory.SONGS).first().primaryLabel)
    assertEquals("Art One", receipts.itemsFor(ReceiptCategory.ARTISTS).first().primaryLabel)
    assertEquals("Sun LP", receipts.itemsFor(ReceiptCategory.ALBUMS).first().primaryLabel)
    assertEquals("Roadtrip", receipts.itemsFor(ReceiptCategory.PLAYLISTS).first().primaryLabel)
    assertTrue(
      receipts
        .itemsFor(ReceiptCategory.PLAYLISTS)
        .first()
        .secondaryLabel
        .contains("playlist-track"),
    )
    assertEquals("Tech Echo Show", receipts.itemsFor(ReceiptCategory.PODCASTS).first().primaryLabel)
    assertEquals(20L, receipts.itemsFor(ReceiptCategory.PODCASTS).first().minutesListened)
    assertTrue(
      receipts.itemsFor(ReceiptCategory.PODCASTS).first().quantityLabel.contains("progress"),
    )
  }

  @Test
  fun canonicalSlideChecklistIsPresentInSpotifyStoryOrder() {
    val expectedPrefix =
      listOf(
        WrappedSlideKind.INTRO_TRACK,
        WrappedSlideKind.TOTAL_MINUTES,
        WrappedSlideKind.LISTENING_AGE,
        WrappedSlideKind.SOUND_STATUS,
        WrappedSlideKind.GENRE_STATS,
        WrappedSlideKind.SONG_STATS,
        WrappedSlideKind.TOP_SONG_JOURNEY,
        WrappedSlideKind.ALBUM_STATS,
        WrappedSlideKind.TOP_PLAYLISTS,
        WrappedSlideKind.PODCAST_STATS,
        WrappedSlideKind.ARTIST_STATS,
        WrappedSlideKind.ARTIST_TRADING_CARDS,
        WrappedSlideKind.LISTENING_PLACE,
        WrappedSlideKind.YEAR_AS_BOOK,
        WrappedSlideKind.TIME_MACHINE,
        WrappedSlideKind.LISTENING_RECEIPTS,
        WrappedSlideKind.THANK_YOU,
        WrappedSlideKind.SUMMARY_POSTER,
      )
    assertEquals(expectedPrefix, WrappedSlideKind.entries)
    assertEquals(17, SlidePalettes.size)
  }

  @Test
  fun listeningPlaceAndYearBookHandleSparseAndRichSignalsGracefully() {
    val place =
      WrappedAnalytics.resolveListeningPlace(
        topGenres = listOf(WrappedGenreItem("Electronic", 60, 10)),
        circadian =
          CircadianSummary(
            activeDaysCount = 12,
            longestStreakDays = 4,
            peakHour = 23,
            peakTimeOfDayLabel = "Night Owl",
            peakMonthLabel = "October",
            nightShare = 0.7f,
            morningShare = 0.05f,
          ),
        countryName = "Japan",
      )
    assertEquals("Tokyo Neon Arcade", place.placeName)
    assertTrue(place.provenanceNote.contains("does not track GPS"))

    val book =
      WrappedAnalytics.generateYearBook(
        yearLabel = "2026",
        topGenres = emptyList(),
        soundStatus =
          SoundStatusProfile(
            type = SoundStatusType.INFINITE_LOOPER,
            headline = SoundStatusType.INFINITE_LOOPER.title,
            description = SoundStatusType.INFINITE_LOOPER.subtitle,
            reasonLine = "Test",
            traits = emptyList(),
          ),
        topArtistName = "Artist Alpha",
        topSongTitle = "Loop Song",
        peakMonthLabel = "July",
        activeMonthsCount = 0,
        uniqueSongsCount = 5,
        totalMinutes = 120L,
        listeningAge =
          ListeningAgeResult(
            age = 22,
            weightedReleaseYear = 2023,
            eraLabel = "2020s",
            eraSharePercent = 100,
            decadeBreakdown = emptyList(),
            tracksWithYearCount = 0,
            isEstimatedFromFallback = true,
          ),
        authorName = null,
      )
    assertEquals("The Track That Never Ended", book.title)
    assertTrue(book.chapters.size >= 2)
    assertEquals(1, book.chapterCount)
  }
}
