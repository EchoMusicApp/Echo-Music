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

    // Understand speaks faithful clear English + concise natural meaning + idiom explanation (eyes-free)
    assertEquals(
      listOf(
        "I am burning up because I want to stay.",
        "I feel strong passion and do not want to leave you.",
        "burnin' up means feeling intense love or emotion",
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

  @Test
  fun keepsVocalizationsAndDuplicateChorusLinesInFlowWithoutExplanations() = runTest {
    val lines =
      listOf(
        ShadowingLine("Aye, aye, aye, aye", 4_000L, 9_000L),
        ShadowingLine("Ooh, ooh, ooh, ooh", 9_000L, 15_000L),
        ShadowingLine("Needless to say, I keep her in check.", 16_000L, 20_000L),
        ShadowingLine("She was a bad-bad, nevertheless.", 20_500L, 24_000L),
        ShadowingLine("Needless to say, I keep her in check.", 45_000L, 49_000L), // duplicate chorus
      )

    val result =
      SentenceGrouper.groupWithStats(
        lines,
        ShadowingConfig(
          groupSentences = true,
          sentenceLengthPreset = SentenceLengthPreset.SHORT,
          skipVocalizations = true,
          skipRepeatedLines = true,
        ),
      )

    assertEquals(5, result.sentences.size)
    assertEquals(2, result.skippedVocalizationsCount)
    assertEquals(1, result.skippedDuplicatesCount)
    assertEquals(SentencePracticeMode.PLAY_ONLY_VOCALIZATION, result.sentences[0].practiceMode)
    assertEquals(SentencePracticeMode.PLAY_ONLY_VOCALIZATION, result.sentences[1].practiceMode)
    assertEquals(SentencePracticeMode.PRACTICE, result.sentences[2].practiceMode)
    assertEquals(SentencePracticeMode.PRACTICE, result.sentences[3].practiceMode)
    assertEquals(SentencePracticeMode.PLAY_ONLY_REPEAT, result.sentences[4].practiceMode)

    // Verify controller plays PLAY_ONLY lines ONCE in order without TTS or double replay
    val clipPlayer = RecordingClipPlayer()
    val speaker = RecordingSpeaker()
    val controller =
      ShadowingController(
        scope = this,
        clipPlayer = clipPlayer,
        speaker = speaker,
        initialConfig =
          ShadowingConfig(
            groupSentences = false,
            sentenceLengthPreset = SentenceLengthPreset.SHORT,
            skipVocalizations = true,
            skipRepeatedLines = true,
            preSpeakGapMs = 0L,
            postSpeakGapMs = 0L,
          ),
      )
    controller.setLines(listOf(lines[2], lines[4])) // 1st = PRACTICE, 2nd = PLAY_ONLY_REPEAT
    controller.togglePlayPause()
    advanceUntilIdle()

    // 3 clips for 1st (listen + slow + normal) + 1 clip for repeat = 4 clips total
    assertEquals(4, clipPlayer.calls.size)
    // Only 1 spoken TTS line (for the first occurrence, not the repeat!)
    assertEquals(1, speaker.spokenTexts.size)
  }

  @Test
  fun mixedSpanishAndEnglishSongPracticesEnglishAndFlowsThroughSpanish() {
    val lines =
      listOf(
        ShadowingLine("Quiero respirar tu cuello despacito", 0L, 4_000L),
        ShadowingLine("I just wanna hold you through the night", 4_500L, 8_000L),
        ShadowingLine("Baby you know my heart stays with you", 8_500L, 12_000L),
      )

    val eval = EnglishLyricsDetector.evaluate(lines.map { it.text })
    assertTrue(eval.isEnglish)

    val grouped =
      SentenceGrouper.groupWithStats(
        lines,
        ShadowingConfig(groupSentences = false, sentenceLengthPreset = SentenceLengthPreset.SHORT),
      )
    assertEquals(3, grouped.sentences.size)
    assertEquals(1, grouped.nonEnglishFlowCount)
    assertEquals(SentencePracticeMode.PLAY_ONLY_NON_ENGLISH, grouped.sentences[0].practiceMode)
    assertEquals(SentencePracticeMode.PRACTICE, grouped.sentences[1].practiceMode)
    assertEquals(SentencePracticeMode.PRACTICE, grouped.sentences[2].practiceMode)
  }

  @Test
  fun rejectsParaphrasedAiStandardEnglishForDictation() {
    val sentence =
      ShadowingSentence(
        id = 0,
        lines = listOf(ShadowingLine("Needless to say, I keep it in check.", 0L, 3_000L)),
        sungText = "Needless to say, I keep it in check.",
        spokenText = "Needless to say, I keep it in check.",
        replacements = emptyList(),
        startMs = 0L,
        endMs = 3_000L,
        explanation =
          SentenceExplanation(
            standardEnglish = "It is obvious that I control my feelings.", // loose paraphrase!
            meaning = "He stays calm and in control.",
          ),
      )
    val chosen = ShadowingController.chooseFaithfulDictation(sentence, ShadowingConfig())
    assertEquals("Needless to say, I keep it in check.", chosen)
  }

  @Test
  fun englishDetectorAllowsEnglishAndRejectsPureHindiHinglishAndSpanish() {
    val english =
      EnglishLyricsDetector.evaluate(
        listOf(
          "That Arizona sky burning in your eyes",
          "You look at me and babe I wanna catch on fire",
          "When you look at me and the whole world fades",
        ),
      )
    assertTrue(english.isEnglish)

    val devanagari =
      EnglishLyricsDetector.evaluate(listOf("तुम ही हो अब तुम ही हो", "ज़िन्दगी अब तुम ही हो"))
    assertFalse(devanagari.isEnglish)

    val hinglish =
      EnglishLyricsDetector.evaluate(
        listOf(
          "Tum mere dil ki dhadkan ho",
          "Mera pyaar sirf tumhare liye hai",
          "Kabhi saath na chhodna yaar",
        ),
      )
    assertFalse(hinglish.isEnglish)

    val spanish =
      EnglishLyricsDetector.evaluate(
        listOf(
          "Que pero porque para con una noche",
          "Te quiero amor en mi vida sin mas",
        ),
      )
    assertFalse(spanish.isEnglish)
  }

  @Test
  fun wakaWakaSkipsSpanishAndChantsWhilePracticingEnglish() {
    val lines =
      listOf(
        ShadowingLine("You're a good soldier", 0L, 3_000L),
        ShadowingLine("Choosing your battles", 3_100L, 6_000L),
        ShadowingLine("Tsamina mina, eh, eh", 6_200L, 9_000L),
        ShadowingLine("Waka waka, eh, eh", 9_100L, 12_000L),
        ShadowingLine("Tsamina mina zangalewa", 12_100L, 15_000L),
        ShadowingLine("Porque esto es Africa", 15_100L, 18_000L),
        ShadowingLine("Because this is Africa", 18_100L, 21_000L),
      )
    assertTrue(EnglishLyricsDetector.evaluate(lines.map { it.text }).isEnglish)
    val grouped =
      SentenceGrouper.groupWithStats(
        lines,
        ShadowingConfig(groupSentences = false, sentenceLengthPreset = SentenceLengthPreset.SHORT),
      )
    assertEquals(SentencePracticeMode.PRACTICE, grouped.sentences[0].practiceMode)
    assertEquals(SentencePracticeMode.PRACTICE, grouped.sentences[1].practiceMode)
    assertEquals(SentencePracticeMode.PLAY_ONLY_NON_ENGLISH, grouped.sentences[2].practiceMode)
    assertEquals(SentencePracticeMode.PLAY_ONLY_NON_ENGLISH, grouped.sentences[3].practiceMode)
    assertEquals(SentencePracticeMode.PLAY_ONLY_NON_ENGLISH, grouped.sentences[4].practiceMode)
    assertEquals(SentencePracticeMode.PLAY_ONLY_NON_ENGLISH, grouped.sentences[5].practiceMode)
    assertEquals(SentencePracticeMode.PRACTICE, grouped.sentences[6].practiceMode)
  }

  @Test
  fun firesOnTrackCompletedWhenSongEnds() = runTest {
    var completed = false
    val controller =
      ShadowingController(
        scope = this,
        clipPlayer = RecordingClipPlayer(),
        speaker = RecordingSpeaker(),
        initialConfig = ShadowingConfig(autoAdvanceToNextSong = true, preSpeakGapMs = 0L, postSpeakGapMs = 0L),
        onTrackCompleted = { completed = true },
      )
    controller.setLines(listOf(ShadowingLine("We are almost there tonight.", 0L, 2_000L)))
    controller.togglePlayPause()
    advanceUntilIdle()
    assertTrue(completed)
  }

  @Test
  fun handlesAccentedSpanishMixedLinesAndPoeticEnglishWithoutFalsePositives() {
    // Accented Spanish word mixed with one English word must NOT be spoken as English
    assertFalse(EnglishLyricsDetector.isEnglishLine("Baby, qué bonito"))
    assertFalse(EnglishLyricsDetector.isEnglishLine("¿Cómo estás corazón?"))
    // English lines containing 'solo' or 'eh' or poetic imagery MUST stay English practice
    assertTrue(EnglishLyricsDetector.isEnglishLine("Flying solo tonight"))
    assertTrue(EnglishLyricsDetector.isEnglishLine("California gold, shimmering softly"))
    assertTrue(EnglishLyricsDetector.isEnglishLine("Golden sunsets fading"))
    assertTrue(EnglishLyricsDetector.isEnglishLine("It's cold outside, eh?"))
  }

  @Test
  fun normalizesApostropheContractionsAndSubjectAwareAint() {
    assertEquals("I am not scared", SpokenTextNormalizer.normalize("I ain't scared").spokenText)
    assertEquals("you are not ready", SpokenTextNormalizer.normalize("you ain't ready").spokenText)
    assertEquals("she is not leaving", SpokenTextNormalizer.normalize("she ain't leaving").spokenText)
    assertEquals("rock and roll", SpokenTextNormalizer.normalize("rock n' roll").spokenText)
    assertEquals("get them all", SpokenTextNormalizer.normalize("get 'em all").spokenText)
    assertEquals("little baby", SpokenTextNormalizer.normalize("lil' baby").spokenText)
  }

  @Test
  fun duplicateTimestampLinesUseNextStrictlyGreaterBoundary() {
    val entries =
      listOf(
        LyricsEntry(time = 10_000L, text = "First overlapping line"),
        LyricsEntry(time = 10_000L, text = "Second overlapping line"),
        LyricsEntry(time = 13_000L, text = "Next line"),
      )
    val lines = ShadowingLyricsMapper.fromRawOrEntries(null, entries, trackDurationMs = 30_000L)
    assertEquals(3, lines.size)
    assertEquals(12_940L, lines[0].endMs)
    assertEquals(12_940L, lines[1].endMs)
  }

  @Test
  fun keepsRealRepeatedVerbsAsPracticeWhileTaggingFillerAdlibs() {
    assertFalse(SentenceGrouper.isVocalizationOnly("Stay, stay, stay"))
    assertFalse(SentenceGrouper.isVocalizationOnly("Love, love, love"))
    assertTrue(SentenceGrouper.isVocalizationOnly("Ay, ay, ay, ay"))
    assertTrue(SentenceGrouper.isVocalizationOnly("Ooh, ooh, ooh, ooh"))
  }

  @Test
  fun preservesAiNonEnglishModeOnNonStructuralRegroupAndRespectsExpandContractionsOff() = runTest {
    val clipPlayer = RecordingClipPlayer()
    val speaker = RecordingSpeaker()
    val controller =
      ShadowingController(
        scope = this,
        clipPlayer = clipPlayer,
        speaker = speaker,
        initialConfig =
          ShadowingConfig(
            groupSentences = false,
            expandContractionsForTts = false,
            preSpeakGapMs = 0L,
            postSpeakGapMs = 0L,
          ),
      )
    controller.setLines(
      listOf(
        ShadowingLine("I'm gonna stay tonight.", 0L, 3_000L),
        ShadowingLine("Canta conmigo ahora", 3_500L, 6_000L),
      ),
    )
    controller.attachExplanations(
      mapOf(
        0 to
          SentenceExplanation(
            standardEnglish = "I am going to stay tonight.",
            meaning = "Non-English lyric", // placeholder should never be spoken
            references = listOf(PhraseExplanation("stay tonight:", "means not leaving yet")),
            isEnglish = true,
          ),
        1 to SentenceExplanation(meaning = "Non-English lyric", isEnglish = false),
      ),
    )

    // Non-structural config toggle must keep sentence 1 as PLAY_ONLY_NON_ENGLISH
    controller.updateConfig { it.copy(skipRepeatedLines = !it.skipRepeatedLines) }
    assertEquals(SentencePracticeMode.PLAY_ONLY_NON_ENGLISH, controller.state.value.sentences[1].practiceMode)

    // expandContractionsForTts = false must speak sung lyric without AI-expanding it
    controller.togglePlayPause()
    advanceUntilIdle()
    assertEquals(
      listOf(
        "I'm gonna stay tonight.",
        "stay tonight means not leaving yet",
      ),
      speaker.spokenTexts,
    )
  }

  @Test
  fun shortLyricWithPronounIFaithfulnessCheckPasses() {
    assertTrue(ShadowingController.isFaithfulToLyric("I go to you", "I go to you"))
    assertFalse(ShadowingController.isFaithfulToLyric("I go to you", "She leaves him alone"))
  }

  @Test
  fun ambiguousHindiOverlapsStayEnglishAndFillersCannotBypassForeignBlock() {
    assertTrue(EnglishLyricsDetector.isEnglishLine("Walking down Main street"))
    assertTrue(EnglishLyricsDetector.isEnglishLine("Hey pal, wait for me"))
    assertTrue(EnglishLyricsDetector.isEnglishLine("That show was sub par"))

    val foreignWithFillers =
      EnglishLyricsDetector.evaluate(
        listOf(
          "♪",
          "Oh yeah",
          "Ooh, ooh, ooh",
          "Quiero bailar contigo toda la noche",
          "Porque mi corazon siente tu amor",
          "Sigueme despacio por la playa",
        ),
      )
    assertFalse(foreignWithFillers.isEnglish)
  }

  @Test
  fun faithfulnessRejectsInjectedNegationAndWildExpansion() {
    assertFalse(ShadowingController.isFaithfulToLyric("I want to stay tonight", "I do not want to stay tonight"))
    assertFalse(
      ShadowingController.isFaithfulToLyric(
        "I want to stay",
        "I really want to stay right here beside you forever and never leave",
      ),
    )
    assertTrue(ShadowingController.isFaithfulToLyric("I wanna stay tonight", "I want to stay tonight"))
  }

  @Test
  fun restoreStatePreservesPhasePausedAndExplanationsWithoutPlaying() = runTest {
    val clipPlayer = RecordingClipPlayer()
    val speaker = RecordingSpeaker()
    val controller =
      ShadowingController(
        scope = this,
        clipPlayer = clipPlayer,
        speaker = speaker,
        initialConfig = ShadowingConfig(groupSentences = false),
      )
    controller.setLines(listOf(ShadowingLine("First line", 0L, 2_000L), ShadowingLine("Second line", 2_500L, 5_000L)))
    controller.restoreState(
      startIndex = 1,
      phase = ShadowingPhase.UNDERSTAND,
      paused = true,
      explanations = mapOf(1 to SentenceExplanation(meaning = "Cached meaning", isEnglish = true)),
    )
    advanceUntilIdle()
    assertEquals(1, controller.state.value.currentIndex)
    assertEquals(ShadowingPhase.UNDERSTAND, controller.state.value.phase)
    assertTrue(controller.state.value.isPaused)
    assertFalse(controller.state.value.isRunning)
    assertEquals("Cached meaning", controller.state.value.sentences[1].explanation?.meaning)
    assertTrue(clipPlayer.calls.isEmpty())
    assertTrue(speaker.spokenTexts.isEmpty())
  }

  @Test
  fun enhancedLrcWordTimestampsApplyGlobalOffset() {
    val raw = "[offset:1000]\n[00:10.00]<00:10.00>Hello <00:11.00>world\n[00:15.00]Next"
    val lines = ShadowingLyricsMapper.fromRawOrEntries(raw, emptyList(), trackDurationMs = 20_000L)
    assertEquals(2, lines.size)
    assertEquals(9_000L, lines[0].startMs)
    assertEquals(9_000L, lines[0].words.first().startMs)
    assertEquals(10_000L, lines[0].words.first().endMs)
  }

  @Test
  fun aiNonEnglishFlagStopsTtsBeforeSpeakingOnPassOne() = runTest {
    val clipPlayer = RecordingClipPlayer()
    val speaker = RecordingSpeaker()
    lateinit var controller: ShadowingController
    controller =
      ShadowingController(
        scope = this,
        clipPlayer = clipPlayer,
        speaker = speaker,
        initialConfig = ShadowingConfig(groupSentences = false, preSpeakGapMs = 0L, postSpeakGapMs = 0L),
        onAwaitExplanation = { id ->
          controller.attachExplanations(mapOf(id to SentenceExplanation(meaning = "Non-English lyric", isEnglish = false)))
        },
      )
    controller.setLines(listOf(ShadowingLine("Ambiguous line", 0L, 2_000L)))
    controller.togglePlayPause()
    advanceUntilIdle()
    assertTrue(speaker.spokenTexts.isEmpty())
    assertEquals(1, clipPlayer.calls.size)
  }

  @Test
  fun doubledConsonantsPreservedAndYaLlRockNRollAndNonAdjacentAintFixed() {
    assertEquals("running", SpokenTextNormalizer.normalize("runnin'").spokenText)
    assertEquals("getting", SpokenTextNormalizer.normalize("gettin'").spokenText)
    assertEquals("sitting", SpokenTextNormalizer.normalize("sittin'").spokenText)
    assertEquals("stopping", SpokenTextNormalizer.normalize("stoppin'").spokenText)
    assertEquals("you all", SpokenTextNormalizer.normalize("ya'll").spokenText)
    assertEquals("rock and roll", SpokenTextNormalizer.normalize("rock 'n' roll").spokenText)
    assertEquals("we just are not leaving", SpokenTextNormalizer.normalize("we just ain't leaving").spokenText)
    assertEquals("I really am not ready", SpokenTextNormalizer.normalize("I really ain't ready").spokenText)
    assertEquals("I know she is not leaving", SpokenTextNormalizer.normalize("I know she ain't leaving").spokenText)
    // Ambiguous bare words must stay untouched without apostrophes
    assertEquals("a fair bout", SpokenTextNormalizer.normalize("a fair bout").spokenText)
    assertEquals("cos of zero", SpokenTextNormalizer.normalize("cos of zero").spokenText)
    assertEquals("Ima wrote a letter", SpokenTextNormalizer.normalize("Ima wrote a letter").spokenText)
    assertEquals("talking about you", SpokenTextNormalizer.normalize("talkin' 'bout ya").spokenText)
  }

  @Test
  fun englishHomographsStayEnglishAndShortForeignLoopsBlocked() {
    assertTrue(EnglishLyricsDetector.isEnglishLine("Original sin"))
    assertTrue(EnglishLyricsDetector.isEnglishLine("Wear fur tonight"))
    assertTrue(EnglishLyricsDetector.isEnglishLine("Drop it in the bin"))
    assertTrue(EnglishLyricsDetector.isEnglishLine("Every pro and con"))
    assertTrue(EnglishLyricsDetector.isEnglishLine("Yo, that beat is loud"))
    assertFalse(EnglishLyricsDetector.evaluate(listOf("Te quiero mucho")).isEnglish)
  }

  @Test
  fun anchoredLrcTimestampsIgnoreInlineBracketsAndFilterInstrumentalsAndMetaTags() {
    val raw =
      "[00:05.00][Instrumental]\n" +
        "[00:08.00](Music)\n" +
        "[00:10.00]Wait until [12:30] tonight\n" +
        "[00:15.00]<00:15.00>Hello {bg}<00:16.00>{agent:v1}world\n" +
        "[00:20.00]End line"
    val lines = ShadowingLyricsMapper.fromRawOrEntries(raw, emptyList(), trackDurationMs = 25_000L)
    assertEquals(3, lines.size)
    assertEquals("Wait until [12:30] tonight", lines[0].text)
    assertEquals(10_000L, lines[0].startMs)
    assertEquals("Hello world", lines[1].text)
    assertEquals(listOf("Hello", "world"), lines[1].words.map { it.text })
  }

  @Test
  fun numbersAndCommonRepeatedWordsAreNotTaggedAsAdlibs() {
    assertFalse(SentenceGrouper.isVocalizationOnly("1999"))
    assertFalse(SentenceGrouper.isVocalizationOnly("24/7"))
    for (word in listOf("Cry", "Try", "Fly", "Play", "Girl", "Home", "Fire", "Rain", "Time")) {
      assertFalse("$word repeated should stay practice", SentenceGrouper.isVocalizationOnly("$word, $word, $word"))
    }
    assertTrue(SentenceGrouper.isVocalizationOnly("Na, na, na, na"))
    assertTrue(SentenceGrouper.isVocalizationOnly("Ooh, ooh, ooh"))
  }

  @Test
  fun faithfulnessRejectsDroppedNegationAndCleansReferencePrefix() {
    assertFalse(ShadowingController.isFaithfulToLyric("I don't want to stay", "I want to stay"))
    assertFalse(ShadowingController.isFaithfulToLyric("I wouldn't go away", "I would go away"))
    assertFalse(ShadowingController.isFaithfulToLyric("Nothing left here", "Everything left here"))
    assertTrue(ShadowingController.isFaithfulToLyric("She can't run", "She cannot run"))
    assertTrue(ShadowingController.isFaithfulToLyric("I don't know", "I do not know"))
    assertEquals("feeling lonely", ShadowingController.cleanReferenceExplanation("refers to feeling lonely"))
    assertEquals("really tired", ShadowingController.cleanReferenceExplanation("means really tired"))
    assertEquals("deep sadness", ShadowingController.cleanReferenceExplanation("is deep sadness"))
  }

  @Test
  fun structuralRegroupMidRunRestartsLoopWithoutStaleIndex() = runTest {
    val clipPlayer = RecordingClipPlayer()
    val speaker = RecordingSpeaker()
    lateinit var controller: ShadowingController
    var regrouped = false
    val switchingClipPlayer =
      object : AudioClipPlayer {
        override suspend fun playClip(startMs: Long, endMs: Long, speed: Float, onProgress: (Float) -> Unit) {
          clipPlayer.playClip(startMs, endMs, speed, onProgress)
          if (!regrouped) {
            regrouped = true
            controller.updateConfig { it.copy(groupSentences = false) }
          }
        }

        override fun pause() = Unit
      }
    controller =
      ShadowingController(
        scope = this,
        clipPlayer = switchingClipPlayer,
        speaker = speaker,
        initialConfig =
          ShadowingConfig(
            groupSentences = true,
            sentenceLengthPreset = SentenceLengthPreset.MEDIUM,
            enableSlowReplay = false,
            enableNormalReplay = false,
            preSpeakGapMs = 0L,
            postSpeakGapMs = 0L,
          ),
      )
    controller.setLines(
      listOf(
        ShadowingLine("That desert light is bright,", 0L, 2_000L),
        ShadowingLine("and I stay all night.", 2_100L, 4_000L),
      ),
    )
    controller.togglePlayPause()
    advanceUntilIdle()
    assertTrue(regrouped)
    assertEquals(2, controller.state.value.sentences.size)
    assertEquals(ShadowingPhase.COMPLETED, controller.state.value.phase)
    assertFalse(controller.state.value.isRunning)
  }

  @Test
  fun loopCurrentSentenceBreaksOnAiNonEnglishFlag() = runTest {
    val clipPlayer = RecordingClipPlayer()
    val speaker = RecordingSpeaker()
    lateinit var controller: ShadowingController
    controller =
      ShadowingController(
        scope = this,
        clipPlayer = clipPlayer,
        speaker = speaker,
        initialConfig =
          ShadowingConfig(
            groupSentences = false,
            loopCurrentSentence = true,
            autoAdvance = false,
            preSpeakGapMs = 0L,
            postSpeakGapMs = 0L,
          ),
        onAwaitExplanation = { id ->
          controller.attachExplanations(mapOf(id to SentenceExplanation(meaning = "Non-English lyric", isEnglish = false)))
        },
      )
    controller.setLines(listOf(ShadowingLine("Ambiguous line", 0L, 2_000L)))
    controller.togglePlayPause()
    advanceUntilIdle()
    assertTrue(speaker.spokenTexts.isEmpty())
    assertEquals(1, clipPlayer.calls.size)
    assertFalse(controller.state.value.isRunning)
  }

  @Test
  fun mapperRegexesAreAndroidIcuSafeAndStripTags() {
    // Android's ICU PatternNative rejects unescaped '}' outside character classes (e.g. `\{[^}]*}`).
    val regexFields =
      ShadowingLyricsMapper::class.java.declaredFields.filter { it.type == Regex::class.java }
    assertTrue("Expected compiled Regex fields on ShadowingLyricsMapper", regexFields.isNotEmpty())
    for (field in regexFields) {
      field.isAccessible = true
      val pattern = (field.get(ShadowingLyricsMapper) as Regex).pattern
      var inCharClass = false
      var escaped = false
      for (idx in pattern.indices) {
        val ch = pattern[idx]
        if (escaped) {
          escaped = false
          continue
        }
        if (ch == '\\') {
          escaped = true
          continue
        }
        if (ch == '[') {
          inCharClass = true
        } else if (ch == ']' && inCharClass) {
          inCharClass = false
        } else if (ch == ']' && !inCharClass) {
          throw AssertionError("Unescaped ']' outside character class in ${field.name}: $pattern")
        } else if (ch == '}' && !inCharClass) {
          // Only allow '}' when matching a real quantifier like {1,3} or {2,}
          val before = pattern.substring(0, idx)
          val openBrace = before.lastIndexOf('{')
          val isQuantifier =
            openBrace >= 0 &&
              (openBrace == 0 || before[openBrace - 1] != '\\') &&
              Regex("""^\d+(?:,\d*)?$""").matches(before.substring(openBrace + 1))
          if (!isQuantifier) {
            throw AssertionError("Unescaped '}' outside quantifier in ${field.name}: $pattern")
          }
        }
      }
    }

    val raw =
      """
      [offset:250]
      [00:10.00][00:20.00]{bg}Hello {agent:v1}world
      [00:13.00]Next line
      """.trimIndent()
    val lines = ShadowingLyricsMapper.fromRawOrEntries(raw, emptyList(), trackDurationMs = 30_000L)
    assertEquals(3, lines.size)
    assertEquals("Hello world", lines[0].text)
    assertEquals(9_750L, lines[0].startMs)
    assertEquals(12_750L, lines[1].startMs)
    assertEquals(19_750L, lines[2].startMs)
  }
}
