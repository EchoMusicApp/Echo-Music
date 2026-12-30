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
  fun mapsLyricsEntriesWithWordTimestampsAndFallbackBackgroundLines() {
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
        LyricsEntry(time = 25_000L, text = ""),
        LyricsEntry(time = 30_000L, text = "We wanna remember tonight."),
      )

    val lines = ShadowingLyricsMapper.fromRawOrEntries(null, entries, trackDurationMs = 45_000L)
    assertEquals(2, lines.size)
    assertEquals(12_350L, lines[0].endMs)
    assertEquals(39_000L, lines[1].endMs)

    // If all entries are tagged background, mapper still recovers them instead of claiming unsynced
    val bgOnly = listOf(LyricsEntry(time = 5_000L, text = "Chorus line", isBackground = true))
    val recovered = ShadowingLyricsMapper.fromRawOrEntries(null, bgOnly, trackDurationMs = 12_000L)
    assertEquals(1, recovered.size)
    assertEquals("Chorus line", recovered[0].text)
  }

  @Test
  fun fallbackParserHandlesEscapedNewlinesCommaDecimalsAndMultiTimestamps() {
    val raw = "\"[0:05,500] First line\\n[00:10.00][00:20.00] Chorus line\\n[00:14.00]\""
    val lines = ShadowingLyricsMapper.fromRawOrEntries(raw, emptyList(), trackDurationMs = 30_000L)

    assertEquals(3, lines.size)
    assertEquals(5_500L, lines[0].startMs)
    assertEquals(9_940L, lines[0].endMs)
    assertEquals(10_000L, lines[1].startMs)
    assertEquals(13_940L, lines[1].endMs) // stopped by blank boundary at 14s
    assertEquals(20_000L, lines[2].startMs)
  }

  @Test
  fun defaultFlowRunsListenUnderstandAndDoubleReplaySkippingSpeakStep() = runTest {
    val clipPlayer = RecordingClipPlayer()
    val speaker = RecordingSpeaker()
    val controller =
      ShadowingController(
        scope = this,
        clipPlayer = clipPlayer,
        speaker = speaker,
        initialConfig =
          ShadowingConfig(
            listenSpeed = 1.0f,
            enableSpeakStep = false, // default
            enableSlowReplay = true,
            slowReplaySpeed = 0.85f,
            enableNormalReplay = true,
            normalReplaySpeed = 1.0f,
            preSpeakGapMs = 0L,
            postSpeakGapMs = 0L,
            timingOffsetMs = 200L,
            groupSentences = false,
            expandContractionsForTts = true,
            speakExplanationInUnderstand = true,
          ),
      )

    controller.setLines(listOf(ShadowingLine("I'm burnin' up, 'cause I wanna stay.", 2_000L, 5_000L)))
    controller.attachExplanations(
      mapOf(
        0 to
          SentenceExplanation(
            standardEnglish = "I am burning up because I want to stay.",
            meaning = "I feel strong passion and do not want to leave you.",
            references = listOf(PhraseExplanation("burnin' up", "feeling intense love or emotion")),
            listeningTip = "Notice 'wanna' blends 'want to' together.",
          ),
      ),
    )

    controller.togglePlayPause()
    advanceUntilIdle()

    // Listen (1.0x) -> Replay slow (0.85x) -> Replay normal (1.0x)
    assertEquals(
      listOf(
        Triple(1_800L, 4_800L, 1.0f),
        Triple(1_800L, 4_800L, 0.85f),
        Triple(1_800L, 4_800L, 1.0f),
      ),
      clipPlayer.calls,
    )

    // Understand speaks standard English + concise meaning explanation
    assertEquals(
      listOf(
        "I am burning up because I want to stay.",
        "Meaning: I feel strong passion and do not want to leave you.",
      ),
      speaker.spokenTexts,
    )
    assertEquals(ShadowingPhase.COMPLETED, controller.state.value.phase)
    assertFalse(controller.state.value.isRunning)
  }

  @Test
  fun respectsToggledReplaysAndSpeakStep() = runTest {
    val clipPlayer = RecordingClipPlayer()
    val speaker = RecordingSpeaker()
    val controller =
      ShadowingController(
        scope = this,
        clipPlayer = clipPlayer,
        speaker = speaker,
        initialConfig =
          ShadowingConfig(
            enableSpeakStep = true,
            speakPauseMs = 500L,
            enableSlowReplay = false,
            enableNormalReplay = true,
            preSpeakGapMs = 0L,
            postSpeakGapMs = 0L,
            groupSentences = false,
          ),
      )

    controller.setLines(listOf(ShadowingLine("Hello there.", 1_000L, 3_000L)))
    controller.togglePlayPause()
    advanceUntilIdle()

    // Only Listen + normal Replay (slow replay disabled)
    assertEquals(2, clipPlayer.calls.size)
    assertEquals(1.0f, clipPlayer.calls[0].third)
    assertEquals(1.0f, clipPlayer.calls[1].third)
    assertTrue(controller.state.value.phase == ShadowingPhase.COMPLETED)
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
