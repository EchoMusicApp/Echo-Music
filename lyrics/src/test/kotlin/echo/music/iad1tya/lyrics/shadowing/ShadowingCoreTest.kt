package echo.music.iad1tya.lyrics.shadowing

import echo.music.iad1tya.lyrics.LyricsEntry
import echo.music.iad1tya.lyrics.WordTimestamp
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShadowingCoreTest {

  private class RecordingClipPlayer : AudioClipPlayer {
    val calls = mutableListOf<Triple<Long, Long, Float>>()

    override suspend fun playClip(
      startMs: Long,
      endMs: Long,
      speed: Float,
      onProgress: (Float) -> Unit,
    ) {
      calls.add(Triple(startMs, endMs, speed))
      onProgress(1f)
    }

    override fun pause() = Unit
  }

  private class RecordingSpeaker : SpeechSpeaker {
    val spokenTexts = mutableListOf<String>()

    override suspend fun speak(text: String, rate: Float, voiceName: String?) {
      spokenTexts.add(text)
    }

    override fun stop() = Unit
  }

  @Test
  fun mapsLyricsEntriesWithWordTimestampsAndBlankBoundaries() {
    val entries =
      listOf(
        LyricsEntry(
          time = 10_000L,
          text = "That golden sky",
          words =
            listOf(
              WordTimestamp("That", 10.0, 10.6),
              WordTimestamp("golden", 10.6, 11.4),
              WordTimestamp("sky", 11.4, 12.2),
            ),
        ),
        LyricsEntry(time = 25_000L, text = ""), // blank boundary after instrumental gap
        LyricsEntry(time = 30_000L, text = "We wanna remember tonight."),
      )

    val lines = ShadowingLyricsMapper.fromLyricsEntries(entries, trackDurationMs = 45_000L)

    assertEquals(2, lines.size)
    // Uses word-derived end time (12.2s + 150ms) rather than waiting until 25s
    assertEquals(12_350L, lines[0].endMs)
    assertEquals(30_000L, lines[1].startMs)
    // Capped at maxLineDurationMs (9s)
    assertEquals(39_000L, lines[1].endMs)
  }

  @Test
  fun skipsPlainUnsyncedEntries() {
    val plain = listOf(LyricsEntry(0L, "Line one"), LyricsEntry(0L, "Line two"))
    assertTrue(ShadowingLyricsMapper.fromLyricsEntries(plain).isEmpty())
  }

  @Test
  fun expandsContractionsAndRunsPlaySpeakPauseReplayLoop() = runTest {
    val clipPlayer = RecordingClipPlayer()
    val speaker = RecordingSpeaker()
    val controller =
      ShadowingController(
        scope = this,
        clipPlayer = clipPlayer,
        speaker = speaker,
        initialConfig =
          ShadowingConfig(
            originalSpeed = 1.0f,
            replaySpeed = 0.85f,
            shadowPauseMs = 1_000L,
            preSpeakGapMs = 0L,
            postSpeakGapMs = 0L,
            timingOffsetMs = 200L, // Echo Music offset: audio pos = entry.time - 200ms
            groupSentences = false,
            expandContractionsForTts = true,
          ),
      )

    controller.setLines(
      listOf(
        ShadowingLine("I'm burnin' up, 'cause I wanna stay.", 2_000L, 5_000L),
      ),
    )

    controller.togglePlayPause()
    advanceUntilIdle()

    assertEquals(
      listOf(
        Triple(1_800L, 4_800L, 1.0f),
        Triple(1_800L, 4_800L, 0.85f),
      ),
      clipPlayer.calls,
    )
    assertEquals(
      listOf("I'm burning up, because I want to stay."),
      speaker.spokenTexts,
    )
    assertEquals(ShadowingPhase.COMPLETED, controller.state.value.phase)
    assertFalse(controller.state.value.isRunning)
  }

  @Test
  fun groupsShortPhrasesIntoCompleteSentence() {
    val lines =
      listOf(
        ShadowingLine("That desert light is burnin' bright,", 0L, 3_000L),
        ShadowingLine("and I wanna stay all night.", 3_200L, 6_400L),
        ShadowingLine("We start again tomorrow.", 7_000L, 9_500L),
      )

    val sentences = SentenceGrouper.group(lines, ShadowingConfig(groupSentences = true))
    assertEquals(2, sentences.size)
    assertEquals(
      "That desert light is burnin' bright, and I wanna stay all night.",
      sentences[0].sungText,
    )
    assertEquals(
      "That desert light is burning bright, and I want to stay all night.",
      sentences[0].spokenText,
    )
  }
}
