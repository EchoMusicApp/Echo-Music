package echo.music.iad1tya.playback.crossfade

import echo.music.iad1tya.playback.crossfade.AutomixPlanner.Length
import echo.music.iad1tya.playback.crossfade.AutomixPlanner.Style
import echo.music.iad1tya.playback.crossfade.AutomixPlanner.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import echo.music.iad1tya.playback.audio.SongStructure
import kotlin.math.abs

/** The underwater hand-over: long, both songs heard, the switch as the next one starts to sing. */
class UnderwaterMixTest {
  private fun song(bpm: Float, firstVocal: Long?, lastVocal: Long?, durationMs: Long = 200_000) =
    Track(
      bpm = bpm, confidence = 0.9f, firstBeatOffsetMs = 250, durationMs = durationMs, downbeatOffsetMs = 250,
      headAnchorMs = 250, tailAnchorMs = 250, firstSoundMs = 0, lastSoundMs = durationMs - 500,
      firstVocalMs = firstVocal, lastVocalMs = lastVocal,
    )

  private fun plan(out: Track, next: Track, length: Length = Length.MEDIUM, tailRoomMs: Long = 7_000) =
    AutomixPlanner.plan(out, next, positionMs = 60_000, fadeMs = 8_000, tailRoomMs = tailRoomMs, length = length)!!
      .also { assertTrue("${next.firstVocalMs} ${next.bpm}: ${it.reason} ${it.triggerMs}", it.underwater) }

  private val out = song(90f, 10_000, 182_000)
  private val near = song(92f, 24_000, 190_000)
  private val far = song(120f, 24_000, 190_000)

  private fun landIn(p: AutomixPlanner.Plan) = p.incomingStartMs + p.bassSwapAt * p.overlapMs * p.incomingSpeed

  @Test
  fun theSwitchIsOnTheBarOfTheNextSongsFirstLineAndAfterTheOutgoingVoice() {
    for (next in listOf(near, far)) {
      val p = plan(out, next)
      val off = 24_000 - landIn(p)
      assertTrue("${p.reason}: $off ms from the line", off in -next.periodMs - 30..4 * next.periodMs)
      assertTrue(p.reason, p.triggerMs + p.bassSwapAt * p.overlapMs >= 182_000 - 200)
    }
  }

  @Test
  fun theOverlapFollowsTheLengthPresetInTimeOrNot() {
    for (next in listOf(near, far)) {
      val before = Length.entries.map { l -> plan(out, next, l).let { it.bassSwapAt * it.overlapMs / 1000 } }
      assertTrue("$before", before[0] in 8f..10.1f && before[1] in 15f..18.1f && before[2] in 20f..28.1f)
    }
  }

  @Test
  fun anEarlyLineShortensItAndTheOutgoingSongStaysLongerUnder() {
    val p = plan(out, song(92f, 5_200, 190_000))
    assertTrue(p.reason, p.bassSwapAt * p.overlapMs <= 5_500)
    assertTrue(p.reason, p.overlapMs >= 8_000)
  }

  /** 64 bpm counted at half time, with the room the phone asked to ease the next song back: no bar fitted. */
  @Test
  fun aSlowCountedSongStillGetsItsLongHandOver() {
    val p = plan(song(63.63f, 5_000, 126_390, 139_861), song(124.99f, 21_200, 60_000, 171_301), tailRoomMs = 9_044)
    assertTrue(p.reason, p.bassSwapAt * p.overlapMs >= 14_000)
  }

  /** "it makes the transition in the middle of the verses": wherever the last line ends, the switch waits for it. */
  @Test
  fun theSwitchIsNeverInTheMiddleOfAVerse() {
    for (line in 165_000L..193_000L step 1_700) for (next in listOf(near, far, song(92f, 1_000, 190_000))) for (l in Length.entries) {
      val p = plan(song(90f, 10_000, line), next, l)
      assertTrue("line to $line: ${p.reason}", p.triggerMs + p.bassSwapAt * p.overlapMs >= line - 210 || line > 190_000)
      // Still singing: heard nearly as it is.
      if (p.lineEndsAt > 0.1f) {
        val m = AutomixPlanner.underwaterMix(p, minOf(p.lineEndsAt, p.bassSwapAt * 0.66f) * 0.95f)
        assertTrue("line to $line: $m", m.outGain > 0.95f && m.outLowPass < 0.05f && m.inGain <= 0.55f)
      }
    }
  }

  /** The verse starts with its part (17 s), though the voice is only sure later (21.2 s). */
  @Test
  fun theNextSongTakesOverWhereItsVerseStarts() {
    val next = song(125f, 21_200, 160_000, 171_000).copy(
      parts = listOf(0L to 17_000L, 17_000L to 32_000L, 32_000L to 171_000L).map { (a, b) -> echo.music.iad1tya.playback.audio.SongStructure.Part(a, b, 50) },
    )
    val p = plan(song(63.63f, 5_000, 126_390, 139_861), next)
    assertEquals(p.reason, 17_000f, landIn(p), 1_100f)
  }

  /** Sings to its very end: left on the last change of part that fits, not inside the part. */
  @Test
  fun aSongThatSingsToItsEndIsLeftOnAChangeOfPart() {
    val chorus = 250L + 70 * 2_667
    val parts = listOf(0L to 160_000L, 160_000L to chorus, chorus to 200_000L).map { (a, b) -> echo.music.iad1tya.playback.audio.SongStructure.Part(a, b, 80) }
    for (next in listOf(near, far)) {
      val p = plan(song(90f, 10_000, 199_000).copy(parts = parts), next)
      assertEquals(p.reason, chorus.toFloat(), p.triggerMs + p.bassSwapAt * p.overlapMs, 900f)
    }
  }

  /**
   * "Spie -> Te cacho": the outgoing song sings to its end and the next one from its first second.
   * The switch is on the last change of part, and the outgoing song fades for seconds under the
   * next one's first words, not over a single bar.
   */
  @Test
  fun aNextSongThatSingsAtOnceStillGetsAFadeOfSeconds() {
    val outro = 250L + 68 * 2_667
    val parts = listOf(0L to 150_000L, 150_000L to outro, outro to 200_000L).map { (a, b) -> echo.music.iad1tya.playback.audio.SongStructure.Part(a, b, 80) }
    for (next in listOf(song(92f, 1_000, 190_000), song(120f, 1_000, 190_000))) {
      val p = plan(song(90f, 10_000, 199_000).copy(parts = parts), next)
      assertEquals(p.reason, outro.toFloat(), p.triggerMs + p.bassSwapAt * p.overlapMs, 900f)
      assertTrue(p.reason, p.overlapMs * (1 - p.bassSwapAt) >= 3_900)
    }
  }

  /** "Not in the middle of a verse": with the parts known, a switch while the outgoing song sings is between two of them. */
  @Test
  fun aSwitchBeforeTheLastLineIsAlwaysBetweenTwoParts() {
    for (line in 170_000L..199_000L step 2_300) for (edge in 150_000L..190_000L step 6_100) for (next in listOf(near, far, song(92f, 1_000, 190_000))) {
      val parts = listOf(0L to 120_000L, 120_000L to edge, edge to 200_000L).map { (a, b) -> echo.music.iad1tya.playback.audio.SongStructure.Part(a, b, 70) }
      val p = AutomixPlanner.plan(song(90f, 10_000, line).copy(parts = parts), next, positionMs = 60_000, fadeMs = 8_000, tailRoomMs = 7_000) ?: continue
      if (!p.underwater) continue
      val switch = p.triggerMs + p.bassSwapAt * p.overlapMs
      if (switch >= line - 210) continue
      assertTrue("line $line, parts at 120 s and $edge: switch at $switch, ${p.reason}", listOf(120_000L, edge).any { kotlin.math.abs(switch - it) <= 900 })
    }
  }

  /** "Why no stunts on rap?": with the special effects on, some sung hand-overs end on one, landing on the switch. */
  @Test
  fun someSungHandOversEndOnAStuntThatLandsOnTheSwitch() {
    try {
      AutomixPlanner.specialEffects = true
      var stunts = 0
      var plain = 0
      for (d in 0 until 60) {
        val next = song(88f + d % 12, 12_000 + d % 12 * 400L, 190_000, 200_000 + d * 1_000L)
        val p = plan(song(90f, 10_000, 182_000, 200_000 + d * 700L), next)
        val style = p.crossmix
        if (style == null) { plain++; continue }
        stunts++
        assertTrue(p.reason, style.entersAtEnd && !style.needsBeatMatch)
        // The stunt's beats end where the next song is on its cue, at the end of the blend before it.
        val stuntEnd = p.triggerMs + p.bassSwapAt * p.overlapMs
        assertTrue(p.reason, p.crossmixBeats <= p.bassSwapAt / p.beatFraction + 0.01f)
        // Added to the hand-over, not in place of it: as long as the blend without it.
        AutomixPlanner.specialEffects = false
        val plainOne = plan(song(90f, 10_000, 182_000, 200_000 + d * 700L), next)
        AutomixPlanner.specialEffects = true
        assertTrue("${p.reason} vs ${plainOne.reason}", p.overlapMs >= plainOne.overlapMs - 1 && p.triggerMs == plainOne.triggerMs)
        assertTrue(p.reason, stuntEnd >= 182_000 - 200)
        assertTrue(p.reason, p.incomingStartMs >= 0 && landIn(p) in 9_000f..13_500f + d % 12 * 400)
        val beats = 1f / p.beatFraction
        assertEquals(p.reason, Math.round(beats / 4) * 4f, beats, 1e-3f)
      }
      assertTrue("$stunts stunts, $plain plain", stunts in 1..40 && plain > 0)
    } finally {
      AutomixPlanner.specialEffects = false
    }
    // Off: never.
    for (d in 0 until 24) assertEquals(null, plan(song(90f, 10_000, 182_000, 200_000 + d * 700L), song(88f + d, 12_000, 190_000)).crossmix)
  }

  /**
   * "Biblioteca" -> "Massafghanistan": the outgoing song sings to 5 s from its end, no room after its
   * last line. With no voice known it is left on a change of part (or after the line), a stunt or not.
   */
  @Test
  fun withoutItsVoiceASongIsLeftOnAPartEdgeOrAfterItsLastLine() {
    val parts = listOf(0L to 12_000L, 12_000L to 38_000L, 38_000L to 50_000L, 50_000L to 63_000L, 63_000L to 75_000L,
      75_000L to 101_000L, 101_000L to 113_000L, 113_000L to 126_000L, 126_000L to 133_600L, 133_600L to 149_000L, 149_000L to 153_541L)
      .map { (a, b) -> echo.music.iad1tya.playback.audio.SongStructure.Part(a, b, 50) }
    val biblioteca = song(75.47f, 3_000, 148_300, 153_541).copy(parts = parts)
    val massafghanistan = song(150.26f, 6_500, 150_000, 153_019)
    try {
      AutomixPlanner.specialEffects = true
      val p = AutomixPlanner.plan(biblioteca, massafghanistan, positionMs = 9_668, fadeMs = 8_000, tailRoomMs = 7_000)!!
      // A stunt or not, the switch it lands on is not inside the verse that runs on to 148.3 s.
      val swap = p.triggerMs + p.bassSwapAt * p.overlapMs
      assertTrue(p.reason, swap >= 148_300 - 200 || abs(swap - 133_600) <= 900)
    } finally {
      AutomixPlanner.specialEffects = false
    }
  }

  /**
   * The same pair with the voice known over Biblioteca's last 90 s: its last verse is rapped from
   * 123.6 s to 148.3 s with only breaths in it, and the end has no room after it. The switch is in
   * the pause before that verse (never inside it, whatever part edge is there); a stunt may come
   * before it, over the words, landing on it.
   */
  @Test
  fun aSongRappedToItsEndIsLeftInThePauseBeforeItsLastVerse() {
    val parts = listOf(0L to 12_800L, 12_800L to 31_800L, 31_800L to 44_600L, 44_600L to 57_300L, 57_300L to 70_000L,
      70_000L to 95_400L, 95_400L to 108_200L, 108_200L to 124_000L, 124_000L to 133_600L, 133_600L to 149_500L, 149_500L to 153_541L)
      .map { (a, b) -> echo.music.iad1tya.playback.audio.SongStructure.Part(a, b, 50) }
    val sung = listOf(63_500L..95_000L, 96_000L..120_400L, 123_580L..140_010L, 140_330L..148_330L)
    val voices = echo.music.iad1tya.playback.audio.SongStructure.Voices(63_500, sung)
    val biblioteca = song(75.47f, 3_000, 148_330, 153_541).copy(parts = parts, tailVoices = voices)
    val massafghanistan = song(150.26f, 6_500, 150_000, 153_019)
    for (fx in listOf(false, true)) {
      try {
        AutomixPlanner.specialEffects = fx
        val p = AutomixPlanner.plan(biblioteca, massafghanistan, positionMs = 9_668, fadeMs = 8_000, tailRoomMs = 7_000)!!
        val swap = p.triggerMs + p.bassSwapAt * p.overlapMs
        assertTrue("${p.reason}: $swap", p.underwater && swap in 120_400.0..123_580.0)
      } finally {
        AutomixPlanner.specialEffects = false
      }
    }
  }

  @Test
  fun theVoiceSurvivesTheAnalysisRow() {
    val v = echo.music.iad1tya.playback.audio.SongStructure.Voices(63_500, listOf(70_000L..95_000L, 123_580L..148_330L))
    val sections = listOf(echo.music.iad1tya.playback.audio.SongStructure.Section(0, 12_800, echo.music.iad1tya.playback.audio.SongStructure.Kind.INTRO, 20),
      echo.music.iad1tya.playback.audio.SongStructure.Section(12_800, 153_000, echo.music.iad1tya.playback.audio.SongStructure.Kind.BODY, 60))
    val parts = listOf(echo.music.iad1tya.playback.audio.SongStructure.Part(0, 70_000, 1), echo.music.iad1tya.playback.audio.SongStructure.Part(70_000, 153_000, 2))
    val row = echo.music.iad1tya.playback.audio.SongStructure.withVoices(echo.music.iad1tya.playback.audio.SongStructure.encode(sections, parts, 12_800), v)
    assertEquals(v, echo.music.iad1tya.playback.audio.SongStructure.decodeVoices(row))
    assertEquals(sections, echo.music.iad1tya.playback.audio.SongStructure.decode(row))
    assertEquals(parts, echo.music.iad1tya.playback.audio.SongStructure.decodeParts(row))
    assertEquals(12_800L, echo.music.iad1tya.playback.audio.SongStructure.decodeDrumsIn(row))
    assertEquals(v, echo.music.iad1tya.playback.audio.SongStructure.decodeVoices(echo.music.iad1tya.playback.audio.SongStructure.withVoices(null, v)))
    assertEquals(null, echo.music.iad1tya.playback.audio.SongStructure.decode(echo.music.iad1tya.playback.audio.SongStructure.withVoices(null, v)))
  }

  /**
   * "Malamente" -> "Argento": its last line heard ends at 165.1 s, inside a chorus part that runs to
   * 174 s, and the next song sings at once. The switch was 3 s after that line, in the middle of the
   * chorus: it is at a part's end now, the chorus's (if it fits) or the one before it.
   */
  @Test
  fun afterTheLastLineTheSwitchWaitsForItsPartToEnd() {
    val edges = listOf(0L, 6_000L, 30_000L, 54_000L, 72_000L, 96_000L, 111_000L, 126_000L, 150_000L, 174_000L, 182_001L)
    val parts = edges.zipWithNext { a, b -> echo.music.iad1tya.playback.audio.SongStructure.Part(a, b, 50) }
    val malamente = song(80.14f, 6_000, 165_100, 182_001).copy(parts = parts, lastSoundMs = 177_860)
    val argento = song(78.48f, 200, 160_000, 168_948)
    val p = AutomixPlanner.plan(malamente, argento, positionMs = 8_514, fadeMs = 8_000, tailRoomMs = 7_000)!!
    val swap = p.triggerMs + p.bassSwapAt * p.overlapMs
    assertTrue("${p.reason}: $swap", abs(swap - 150_000) <= 900 || abs(swap - 174_000) <= 900)
  }

  /** The same with its voice known: at the end of its last chorus, and no fade over its words. */
  @Test
  fun inAPauseTheFadeEndsBeforeTheNextLine() {
    val edges = listOf(0L, 6_000L, 30_000L, 54_000L, 72_000L, 96_000L, 111_000L, 126_000L, 150_000L, 174_000L, 182_001L)
    val parts = edges.zipWithNext { a, b -> echo.music.iad1tya.playback.audio.SongStructure.Part(a, b, 50) }
    val sung = listOf(92_000L..149_500L, 151_460L..152_900L, 154_780L..156_260L, 160_800L..161_980L, 162_300L..164_290L, 165_920L..166_560L)
    val voices = echo.music.iad1tya.playback.audio.SongStructure.Voices(92_000, sung)
    val malamente = song(80.14f, 6_000, 165_100, 182_001).copy(parts = parts, lastSoundMs = 177_860, tailVoices = voices)
    val argento = song(78.48f, 200, 160_000, 168_948)
    val p = AutomixPlanner.plan(malamente, argento, positionMs = 8_514, fadeMs = 8_000, tailRoomMs = 7_000)!!
    val swap = p.triggerMs + p.bassSwapAt * p.overlapMs
    val end = p.triggerMs + p.overlapMs
    assertTrue("${p.reason}: $swap..$end", sung.none { it.first < end && it.last > swap + 400 })
    // At the end of its last chorus, not in a pause inside it.
    assertEquals(p.reason, 174_000.0, swap.toDouble(), 900.0)
  }

  /** "Whip Whip" -> "Suzuki": 100 and 96 bpm, too far apart for a voice; the outgoing drums go within 4 s. */
  @Test
  fun twoBeatsThatCannotLockLeaveInABar() {
    val whip = song(100f, 2_000, 104_000, 116_541)
    val suzuki = song(96f, 1_400, 100_000, 114_741)
    val p = AutomixPlanner.plan(whip, suzuki, positionMs = 11_412, fadeMs = 8_000, tailRoomMs = 7_000)!!
    val after = p.overlapMs * (1 - p.bassSwapAt)
    assertTrue("${p.reason}: $after", p.underwater && after <= 4_001)
  }

  private fun analysed(bpm: Float, conf: Float, durationMs: Long, soundEnd: Long, firstVocal: Long, lastVocal: Long, edges: List<Long>, voiceFrom: Long, sung: List<LongRange>, drumsIn: Long? = null) =
    song(bpm, firstVocal, lastVocal, durationMs).copy(
      confidence = conf, lastSoundMs = soundEnd, drumsInMs = drumsIn,
      parts = edges.zipWithNext { a, b -> echo.music.iad1tya.playback.audio.SongStructure.Part(a, b, 50) },
      tailVoices = echo.music.iad1tya.playback.audio.SongStructure.Voices(voiceFrom, sung),
    )

  // As analysed on the phone (2026-12-20 and 21), each left 44 to 71 s before its end.
  private val bullTerrier = analysed(149.75f, 0.22f, 172_988, 169_098, 22_500, 159_084,
    listOf(0, 12_849, 27_273, 46_505, 72_147, 86_571, 107_406, 131_446, 153_883, 168_307, 172_988), 82_988,
    listOf(83_020L..84_396, 85_740L..87_276, 88_844L..90_092, 92_460L..93_132, 94_444L..96_140, 108_908L..156_588, 156_972L..159_084, 161_292L..161_836, 164_044L..165_036, 166_668L..167_436), 12_849)
  private val modelle = analysed(135.08f, 1f, 142_222, 142_118, 1_800, 114_406,
    listOf(0, 14_231, 26_668, 44_436, 69_311, 92_409, 113_730, 142_222), 52_198,
    listOf(52_294L..53_286, 55_174L..58_246, 59_878L..61_574, 63_526L..65_062, 67_078L..68_998, 71_942L..75_078, 75_558L..78_598, 79_238L..81_510, 82_374L..93_190, 93_510L..99_206, 99_558L..100_710, 101_222L..102_726, 103_078L..114_406))
  private val oldFashion = analysed(70.03f, 1f, 170_638, 168_793, 3_000, 167_805,
    listOf(0, 13_711, 27_420, 41_129, 54_837, 78_827, 92_536, 109_672, 123_381, 140_516, 154_225, 170_638), 80_573,
    listOf(80_573L..100_093, 100_509L..102_781, 108_605L..110_365, 112_509L..113_085, 125_725L..167_805))

  @Test
  fun aSongIsNotLeftHalfWayThrough() {
    for (out in listOf(bullTerrier, modelle, oldFashion)) for (next in listOf(song(90.25f, 9_300, 130_000, 146_395), song(62.5f, 900, 190_000, 211_181), song(70.05f, 13_800, 130_000, 141_714))) {
      val p = AutomixPlanner.plan(out, next, positionMs = 15_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
      val left = out.audibleEndMs - p.triggerMs - p.overlapMs
      assertTrue("${out.bpm} -> ${next.bpm}, $left ms left out: ${p.reason}", left <= 32_000)
    }
  }

  /**
   * "Sipario" -> "Polo Sport", as analysed on the phone (2026-12-22): its voice heard without a pause
   * from 37 s to its end, its outro from 92 s. It went to a fade at 104 s, in the middle of the rap.
   * The same for "DbWqfUPVoOo", its voice heard from 45 s to 113 s.
   */
  @Test
  fun aVoiceHeardWithoutAPauseLeavesTheChoiceToTheParts() {
    val sipario = analysed(72.94f, 0.69f, 126_781, 120_163, 29_687, 120_133,
      listOf(0, 16_525, 29_687, 49_429, 72_461, 92_203, 118_526, 126_781), 36_773, listOf(36_773L..120_133))
    val other = analysed(85.14f, 0.91f, 117_601, 114_043, 27_625, 112_617,
      listOf(0, 22_963, 45_514, 59_608, 90_615, 113_166, 117_601), 27_593, listOf(27_625L..44_873, 45_225L..112_617))
    val polo = song(84f, 11_565, 159_592, 168_344)
    for ((out, edges) in listOf(sipario to listOf(72_461.0, 92_203.0), other to listOf(59_608.0, 90_615.0))) {
      val p = AutomixPlanner.plan(out, polo, positionMs = 20_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
      val swap = p.triggerMs + p.bassSwapAt * p.overlapMs
      assertTrue("${p.reason}: $swap", p.underwater && edges.any { abs(swap - it) <= 900 })
    }
  }

  /** Its part over at 92.2 s, its phrase at 94.3 s: the switch waits for the breath, the next song's line with it. */
  @Test
  fun aLineRunningPastThePartsEndIsLeftOnItsBreath() {
    val voices = SongStructure.Voices(36_773, listOf(36_773L..120_133), breaths = listOf(88_100L, 94_330L, 104_000L))
    assertEquals(voices, SongStructure.decodeVoices(SongStructure.withVoices("I:0:1000:5", voices)))
    val sipario = analysed(72.94f, 0.69f, 126_781, 120_163, 29_687, 120_133,
      listOf(0, 16_525, 29_687, 49_429, 72_461, 92_203, 118_526, 126_781), 36_773, listOf(36_773L..120_133)).copy(tailVoices = voices)
    val polo = song(84f, 11_565, 159_592, 168_344)
    val plain = AutomixPlanner.plan(sipario.copy(tailVoices = voices.copy(breaths = emptyList())), polo, positionMs = 20_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    val p = AutomixPlanner.plan(sipario, polo, positionMs = 20_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    fun swap(x: AutomixPlanner.Plan) = x.triggerMs + x.bassSwapAt.toDouble() * x.overlapMs
    assertTrue("${p.reason}: ${swap(p)}", abs(swap(p) - 94_330) <= 150)
    // The next song where it was: its first line just after the switch.
    assertEquals(plain.incomingStartMs, p.incomingStartMs)
    assertEquals(swap(p) - swap(plain), (p.triggerMs - plain.triggerMs).toDouble(), 1.0)
    assertEquals(plain.overlapMs, p.overlapMs)
  }

  /** When it comes to the plain fade, it starts where a section ends, not in the middle of one. */
  @Test
  fun theFadeStartsWhereASectionEnds() {
    val parts = listOf(0L to 60_000L, 60_000L to 92_203L, 92_203L to 118_526L, 118_526L to 126_781L)
      .map { (a, b) -> echo.music.iad1tya.playback.audio.SongStructure.Part(a, b, 50) }
    val beatless = song(72.94f, null, null, 126_781).copy(parts = parts, lastSoundMs = 120_163, confidence = 0.9f)
    val p = AutomixPlanner.plan(beatless, song(84f, null, null, 168_344), positionMs = 20_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    assertTrue("${p.reason}: ${p.triggerMs}", abs(p.triggerMs - 92_203) <= 1 || !p.fade)
  }

  /** "Paradiso" -> "Bull Terrier": 72 and 80 bpm, its drums in from 12.8 s and its first line at 22.5 s. */
  @Test
  fun twoBeatsThatCannotLockAreNotLongTogetherBeforeTheSwitchEither() {
    val paradiso = song(71.98f, 14_507, 159_937, 191_161).copy(lastSoundMs = 186_573)
    fun before(next: Track) = AutomixPlanner.plan(paradiso, next, positionMs = 0, fadeMs = 8_000, tailRoomMs = 7_000, length = Length.LONG)!!
      .let { assertTrue(it.reason, it.underwater); it.bassSwapAt * it.overlapMs }
    assertTrue("${before(bullTerrier)}", before(bullTerrier) <= 8_001f)
    // Drums that come in just before the line: the opening without them is heard for as long as asked.
    assertTrue("${before(bullTerrier.copy(drumsInMs = 18_000))}", before(bullTerrier.copy(drumsInMs = 18_000)) >= 14_000f)
  }

  /** A switch on a change of part, not on a round bar inside the verse. */
  @Test
  fun aChangeOfPartWinsOverAnyOtherBar() {
    val verseEnd = 250L + 69 * 2_667
    val parts = listOf(
      echo.music.iad1tya.playback.audio.SongStructure.Part(0, 160_000, 80),
      echo.music.iad1tya.playback.audio.SongStructure.Part(160_000, verseEnd, 80),
      echo.music.iad1tya.playback.audio.SongStructure.Part(verseEnd, 200_000, 40),
    )
    val p = plan(song(90f, 10_000, 172_000).copy(parts = parts), far)
    assertEquals(p.reason, verseEnd.toDouble(), p.triggerMs + p.bassSwapAt * p.overlapMs.toDouble(), 900.0)
  }

  @Test
  fun neverTwoBassesAndNoStepInTheLevels() {
    for (p in listOf(plan(out, near), plan(out, far), plan(out, song(92f, 1_000, 190_000)))) {
      var last = AutomixPlanner.underwaterMix(p, 0f)
      val n = 2_000
      for (i in 0..n) {
        val m = AutomixPlanner.underwaterMix(p, i / n.toFloat())
        assertTrue("$i", (1 - m.outBassCut) + (1 - m.inBassCut) <= 1.001f)
        assertTrue("$i ${p.reason}", kotlin.math.abs(m.outGain - last.outGain) < 0.03f && kotlin.math.abs(m.outLowPass - last.outLowPass) < 0.03f)
        last = m
      }
      val end = AutomixPlanner.underwaterMix(p, 1f)
      assertEquals(0f, end.outGain, 1e-3f)
      assertEquals(1f, end.inGain, 1e-3f)
      assertEquals(0f, end.inHighPass + end.inMidCut + end.inBassCut, 1e-3f)
    }
  }

  @Test
  fun bothSongsAreHeardForMostOfTheOverlapAndApartTheOutgoingBeatGivesWay() {
    for (next in listOf(near, far)) {
      val p = plan(out, next)
      val heard = (0..1_000).count { AutomixPlanner.underwaterMix(p, it / 1_000f).let { m -> m.outGain > 0.3f && m.inGain > 0.3f } } / 1_000f
      assertTrue("${p.reason}: $heard", heard * p.overlapMs >= 13_000)
      // In time it keeps its bass to the switch; at another tempo its beat is gone just before.
      if (p.style == Style.SMOOTH) assertEquals(1f, AutomixPlanner.underwaterMix(p, p.bassSwapAt * 0.985f).outBassCut, 1e-3f)
      else assertEquals(0f, AutomixPlanner.underwaterMix(p, p.bassSwapAt * 0.8f).outBassCut, 1e-3f)
    }
  }
}
