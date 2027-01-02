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
  /** Its beat comes in with its first line: an opening without drums. */
  private val far = song(120f, 24_000, 190_000).copy(drumsInMs = 24_000)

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
   * 123.6 s to 148.3 s with only breaths in it, and the end has no room for a blend after it. The
   * switch is after that verse (never inside it, whatever part edge is there), the blend going on
   * after the song's end; it was in the pause before the verse, all of it left out.
   */
  @Test
  fun aSongRappedToItsEndHasItsLastVerseHeard() {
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
        assertTrue("${p.reason}: $swap", p.underwater && swap in 148_130.0..153_541.0)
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

  /** "Whip Whip" -> "Suzuki" with its tempo further off, 100 and 93 bpm: too far apart to lock; the outgoing drums go within 4 s. */
  @Test
  fun twoBeatsThatCannotLockLeaveInABar() {
    val whip = song(100f, 2_000, 104_000, 116_541)
    val suzuki = song(93f, 1_400, 100_000, 114_741)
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
      // At the end of a part, or with its last word.
      assertTrue("${p.reason}: $swap", p.underwater && (edges.any { abs(swap - it) <= 900 } || abs(swap - out.lastVocalMs!!) <= 900))
    }
  }

  /** Its part over at 92.2 s, its phrase at 94.3 s: better left on the breath than on the bar line. */
  @Test
  fun aLineRunningPastThePartsEndIsLeftOnItsBreath() {
    val voices = SongStructure.Voices(36_773, listOf(36_773L..120_133), breaths = listOf(88_100L, 94_330L, 104_000L))
    assertEquals(voices, SongStructure.decodeVoices(SongStructure.withVoices("I:0:1000:5", voices)))
    val sipario = analysed(72.94f, 0.69f, 126_781, 120_163, 29_687, 120_133,
      listOf(0, 16_525, 29_687, 49_429, 72_461, 92_203, 118_526, 126_781), 36_773, listOf(36_773L..120_133)).copy(tailVoices = voices)
    val exit = SongExit(sipario, 20_000.0)
    fun cost(t: Double) = exit.cost(t, dance = false, nextSings = true)
    for (t in listOf(92_203.0, 93_400.0, 95_600.0)) assertTrue("$t", cost(94_330.0) < cost(t))
  }

  /** "It always changes on the last words": sung up to the switch, the voice stays whole and in front to its last beat. */
  @Test
  fun aVoiceSungUpToTheSwitchIsHeardOutWhole() {
    for (next in listOf(near, far)) for (l in Length.entries) {
      val whole = plan(out, next, l)
      val p = whole.copy(lineEndsAt = whole.bassSwapAt, wholeToSwitch = true)
      val beat = p.beatFraction
      for (i in 0..100) {
        val x = (p.bassSwapAt - 1.5f * beat) * i / 100f
        val m = AutomixPlanner.underwaterMix(p, x)
        assertTrue("$i: $m", m.outGain > 0.99f && m.outLowPass < 0.01f && m.outBassCut < 0.01f && m.outMidCut < 0.01f)
        assertTrue("$i: $m", m.inGain <= 0.51f && m.inMidCut > 0.4f)
      }
      // Still whole a quarter of a beat before it, and the next one whole right after it.
      assertTrue(AutomixPlanner.underwaterMix(p, p.bassSwapAt - 0.26f * beat).outGain > 0.98f)
      val on = AutomixPlanner.underwaterMix(p, p.bassSwapAt + 0.25f * beat)
      assertTrue("$on", on.inGain > 0.99f && on.inBassCut < 0.01f && on.inHighPass < 0.01f)
      // No step on the way.
      var last = AutomixPlanner.underwaterMix(p, 0f)
      for (i in 1..4_000) AutomixPlanner.underwaterMix(p, i / 4_000f).let { m ->
        assertTrue("$i", abs(m.outGain - last.outGain) < 0.03f && abs(m.outLowPass - last.outLowPass) < 0.03f && abs(m.inGain - last.inGain) < 0.03f)
        last = m
      }
    }
  }

  /** The next song takes over where its beat comes in with the voice, not on the bar of a pickup or on its intro. */
  @Test
  fun theNextSongTakesOverWhereItsBeatComesInWithTheVoice() {
    fun next(line: Long, attack: Long, energy: Int) = song(90f, line, 190_000).copy(
      sections = SongStructure.decode("I:0:$attack:$energy;D:$attack:60000:95;B:60000:190000:90"),
    )
    val bar = 4 * 60_000.0 / 90
    val attack = (250 + 7 * bar).toLong()
    // A pickup of a second before the beat.
    assertEquals(attack.toFloat(), landIn(plan(out, next(attack - 1_000, attack, 60))), 60f)
    // Words over a quiet intro, 12 s before the beat: there, with only a bar of it under the other voice.
    plan(out, next(attack - 12_000, attack, 10)).let { p ->
      assertEquals(p.reason, attack.toFloat(), landIn(p), 60f)
      assertTrue(p.reason, p.bassSwapAt * p.overlapMs <= bar + 1)
    }
    // Words 5 s before it, or over an intro as loud as the song: the verse starts with them.
    assertTrue(landIn(plan(out, next(attack - 5_300, attack, 10))) < attack - 2_000)
    assertTrue(landIn(plan(out, next(attack - 12_000, attack, 80))) < attack - 8_000)
  }

  /** "sdVvp61_M0I": sung from 13.5 s with its drums from 17.3 s; the part at full power, at 27.6 s, is not its entry. */
  @Test
  fun aVerseWithItsDrumsInIsTheEntryNotTheFirstLoudPart() {
    fun next(drums: Long?) = song(70.03f, 13_200, 150_000).copy(
      sections = SongStructure.decode("I:0:27564:29;D:27564:54980:99;B:54980:168121:91"),
      parts = SongStructure.decodeParts("|0:13856:28;13856:27564:42;27564:168121:68"),
      drumsInMs = drums,
    )
    assertTrue(landIn(plan(out, next(17_283))) < 16_000)
    // Its beat only with that part: the words before it are its intro.
    assertTrue(landIn(plan(out, next(27_564))) > 26_000)
  }

  /** No voice heard and a song already going: it is not entered at its first loud part, most of a minute in. */
  @Test
  fun aSongAlreadyGoingIsNotEnteredFarIntoIt() {
    fun next(energy: Int, drums: Long) = song(140f, null, 190_000).copy(
      sections = SongStructure.decode("I:0:56500:$energy;D:56500:120000:99;B:120000:190000:97"), drumsInMs = drums)
    fun entry(t: Track) = plan(out, t).let { assertTrue(it.reason, it.underwater); landIn(it) }
    // Its drums in from the start: its opening, heard from its first bars.
    assertTrue(entry(next(61, 1_200)) < 30_000)
    // Its drums at 25.6 s: there.
    assertEquals(25_600f, entry(next(49, 25_600)), 900f)
    // A quiet intro all along: the song starts for good with that part.
    assertTrue(entry(next(20, 56_500)) > 50_000)
  }

  /** Two tempos apart, the next song's drums in 7.7 s before its entry: not both beats for that long. */
  @Test
  fun twoDrumKitsApartInTempoAreNotLongTogether() {
    val next = song(82f, 24_000, 190_000).copy(drumsInMs = 16_300)
    val p = AutomixPlanner.plan(song(100f, 10_000, 172_000), next, positionMs = 0, fadeMs = 8_000, tailRoomMs = 7_000, length = Length.LONG)!!
    // It takes over where they come in.
    assertTrue(p.reason, p.underwater && abs(landIn(p) - 16_300) < 1_500 && beatsTogether(p, next) <= 3_600f)
  }

  /** The switch never goes back into the last line, nor on into the next part's first one. */
  @Test
  fun aBreathInAnotherLineDoesNotMoveTheSwitch() {
    val edge = 250L + 64 * 2_667
    val parts = listOf(0L to 150_000L, 150_000L to edge, edge to 200_000L).map { (a, b) -> SongStructure.Part(a, b, 80) }
    fun swap(ranges: List<LongRange>, breaths: List<Long>) = AutomixPlanner.plan(
      song(90f, 10_000, 199_000).copy(parts = parts, tailVoices = SongStructure.Voices(110_000, ranges, breaths)),
      far, positionMs = 60_000, fadeMs = 8_000, tailRoomMs = 7_000)!!.let { it.triggerMs + it.bassSwapAt.toDouble() * it.overlapMs }
    val whole = listOf(110_100L..199_000L)
    assertEquals(edge.toDouble(), swap(whole, listOf(edge - 1_200, edge + 3_000)), 60.0)
    assertEquals(edge + 1_500.0, swap(whole, listOf(edge - 1_200, edge + 1_500)), 60.0)
  }

  /** The last word 1 s after a part's edge, with room after it ("Ad24") and without ("AbvF"): heard, whatever the grids. */
  @Test
  fun theLastWordJustAfterAnEdgeIsNotLeftOut() {
    val room = song(98.04f, 0, 147_828, 166_598).copy(
      headAnchorMs = 9, tailAnchorMs = 137_090, firstBeatOffsetMs = 587, downbeatOffsetMs = 2_423, lastSoundMs = 166_172,
      sections = SongStructure.decode("I:0:26935:44;D:26935:48966:90;B:48966:146881:93;O:146881:166598:55"),
      parts = SongStructure.decodeParts("|0:19591:41;19591:31831:74;31831:46518:61;46518:68549:51;68549:88132:76;88132:110163:52;110163:127298:63;127298:146881:67;146881:166598:41"),
      tailVoices = SongStructure.decodeVoices("#76532;76692-78612;79860-127700;128148-137588;138068-147828"),
    )
    val none = song(62.98f, 3_776, 87_041, 93_333).copy(
      headAnchorMs = 2_014, tailAnchorMs = 64_712, firstBeatOffsetMs = 894, downbeatOffsetMs = 3_752, lastSoundMs = 88_907,
      parts = SongStructure.decodeParts("|0:9635:55;9635:36311:1;36311:51554:13;51554:85851:7;85851:93333:30"),
      tailVoices = SongStructure.decodeVoices("#3297;3297-5057;5377-9281;14497-15745;17569-19649;21281-24225;25505-87041"),
    )
    for ((out, last) in listOf(room to 147_828, none to 87_041)) for (bpm in listOf(98f, 100f, 63f, 130f)) {
      val p = AutomixPlanner.plan(out, song(bpm, 9_000, 150_000, 165_000), positionMs = 20_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
      val swap = p.triggerMs + p.bassSwapAt.toDouble() * p.overlapMs
      assertTrue("$bpm ${p.reason}: $swap for a last word at $last", swap >= last - 210)
    }
  }

  /** "PASSI": a change of sound inside a line at 165.1 s, its last chorus over at 190.1 s, a section's edge: left there. */
  @Test
  fun aSectionsEdgeWinsOverAChangeOfSoundInsideALine() {
    val passi = song(96.01f, 12_000, 190_129, 198_761).copy(
      headAnchorMs = 10_137, tailAnchorMs = 147_631, firstBeatOffsetMs = 137, downbeatOffsetMs = 137, lastSoundMs = 195_083,
      sections = SongStructure.decode("I:0:10137:0;D:10137:147631:90;D:147631:170130:97;B:170130:190129:99;O:190129:198761:56"),
      parts = SongStructure.decodeParts("|0:132631:0;132631:152630:22;152630:165130:95;165130:180129:93;180129:198761:64"),
      tailVoices = SongStructure.decodeVoices("#108753;143249-157841;158481-164209;164529-167313;169617-170897;171217-174161;174545-179153;179601-185233;185777-187121;189617-190129"),
    )
    val p = AutomixPlanner.plan(passi, far, positionMs = 60_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    val swap = p.triggerMs + p.bassSwapAt.toDouble() * p.overlapMs
    assertEquals(p.reason, 190_129.0, swap, 60.0)
    // The last line heard at 187.1 s and a snatch at 189.6 s: one chorus, not faded before it is over.
    val half = AutomixPlanner.plan(passi.copy(lastVocalMs = 187_121), far, positionMs = 60_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    assertEquals(half.reason, 190_129.0, half.triggerMs + half.bassSwapAt.toDouble() * half.overlapMs, 60.0)
    assertTrue("${half.reason}: ${half.lineEndsAt}", half.wholeToSwitch && half.bassSwapAt - half.lineEndsAt < 0.01f)
    // Ending with its last word, no room after it: sung out all the same, never left in the line at 165.1 s.
    val sooner = AutomixPlanner.plan(passi.copy(lastSoundMs = 190_000), far, positionMs = 60_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    val at = sooner.triggerMs + sooner.bassSwapAt.toDouble() * sooner.overlapMs
    assertTrue("${sooner.reason}: $at", sooner.pastEnd && at in 189_900.0..190_200.0)
  }

  /** "Biblioteca" as analysed on the phone: its section over at 146.3 s, its last line at 148.3 s, 5 s before the end of the file: sung out. */
  @Test
  fun aLastLineNearTheEndIsSungOutUnderAShorterFade() {
    val biblioteca = song(75.49f, 6_411, 148_333, 153_541).copy(
      headAnchorMs = 3_232, tailAnchorMs = 125_638, firstBeatOffsetMs = 53, downbeatOffsetMs = 53, lastSoundMs = 153_013,
      sections = SongStructure.decode("I:0:12770:45;D:12770:44563:90;B:44563:146304:95;O:146304:153541:36"),
      parts = SongStructure.decodeParts("|0:12770:15;12770:31846:49;31846:44563:78;44563:57281:40;57281:69998:31;69998:95434:23;95434:108151:80;108151:124048:30;124048:133586:36;133586:149483:50;149483:153541:71"),
      tailVoices = SongStructure.decodeVoices("#63533;64685-65325;65837-66829;67373-76717;77133-77805;78381-82701;83885-88333;89069-108237;108557-148333"),
    )
    // Heard with one pause less, its last verse is 40 s long and no edge is outside it.
    val oneVerse = biblioteca.copy(tailVoices = SongStructure.decodeVoices("#63530;64714-66826;67210-76714;77098-77802;78410-82666;83882-88330;89066-107626;108554-148330"))
    for (length in AutomixPlanner.Length.entries) for (out in listOf(biblioteca, oneVerse)) {
      val p = AutomixPlanner.plan(out, song(150.26f, 6_600, 150_000, 153_019), positionMs = 20_000, fadeMs = 8_000, tailRoomMs = 7_000, length = length)!!
      val swap = p.triggerMs + p.bassSwapAt.toDouble() * p.overlapMs
      assertTrue("$length ${p.reason}: $swap", p.underwater && swap >= 148_300.0 && p.wholeToSwitch)
    }
  }

  /**
   * "64 Barre di Terrore" and "Da Solo" as analysed on the phone (2026-12-27): rapped to 1 and 0.6 s
   * from their end with hardly a pause, they were left 22 and 32 s before it, in the middle of a line.
   * The switch comes after the last word, and the blend goes on after the song's end.
   */
  @Test
  fun aSongRappedToItsVeryEndIsHeardToItsLastWord() {
    fun row(bpm: Float, conf: Float, first: Long, last: Long, duration: Long, sound: Long, head: Long, tail: Long, row: String) = song(bpm, first, last, duration).copy(
      confidence = conf, headAnchorMs = head, tailAnchorMs = tail, firstBeatOffsetMs = head, downbeatOffsetMs = head, lastSoundMs = sound,
      sections = SongStructure.decode(row), parts = SongStructure.decodeParts(row), tailVoices = SongStructure.decodeVoices(row))
    val barre = row(185.59f, 0.65f, 1_536, 187_237, 189_501, 188_433, 266, 159_649,
      "I:0:31302:47;D:31302:41647:100;B:41647:93374:94;K:93374:103719:56;D:103719:114064:98;K:114064:124410:50;D:124410:134755:96;B:134755:186482:95;O:186482:189501:14;M:1559|0:10611:44;10611:30008:59;30008:44233:54;44233:64924:46;64924:80442:63;80442:105012:49;105012:125703:29;125703:146393:51;146393:164498:57;164498:189501:54#99493;99877-116581;117413-122885;123301-124805;125125-187237;b153397;b163749;b164629;b181957;b184565")
    val solo = row(119.99f, 0.94f, 16_000, 240_435, 244_121, 241_077, 136, 214_150,
      "I:0:16137:10;D:16137:32138:100;B:32138:48139:76;D:48139:64140:96;B:64140:96142:93;K:96142:112143:23;D:112143:128144:99;B:128144:160146:83;D:160146:176147:99;B:176147:208149:94;K:208149:224150:59;D:224150:240151:99;O:240151:244227:0;M:14136|0:16137:53;16137:44138:49;44138:76140:36;76140:96142:38;96142:112143:53;112143:128144:92;128144:154145:47;154145:176147:50;176147:188147:57;188147:208149:39;208149:224150:29;224150:244227:73#154227;154227-218483;218963-221011;221331-222131;223443-224787;225139-228467;229395-236915;237459-240435")
    try {
      for (fx in listOf(false, true)) for (length in AutomixPlanner.Length.entries) for ((out, last) in listOf(barre to 187_237, solo to 240_435)) {
        AutomixPlanner.specialEffects = fx
        for (next in listOf(song(94f, 5_440, 127_933, 154_261), song(130.01f, 16_128, 205_662, 223_886), song(84f, 900, 159_592, 168_344))) {
          val p = AutomixPlanner.plan(out, next, positionMs = 20_000, fadeMs = 8_000, tailRoomMs = 7_000, length = length)!!
          val swap = p.triggerMs + p.bassSwapAt.toDouble() * p.overlapMs
          assertTrue("$length ${p.reason}: $swap", p.underwater && p.pastEnd && swap >= last - 210 && swap <= out.audibleEndMs)
          assertTrue("$length ${p.reason}: to ${p.triggerMs + p.overlapMs}", p.triggerMs + p.overlapMs <= out.audibleEndMs + 8_100)
        }
      }
    } finally {
      AutomixPlanner.specialEffects = false
    }
    // One whose words are over with room left ends inside the song.
    plan(song(90f, 10_000, 170_000), song(90f, 12_000, 190_000)).let { assertTrue(it.reason, !it.pastEnd) }
  }

  /** A stunt does not cover the last line: eight beats of it under a voice were its last words lost. */
  @Test
  fun aStuntLeavesTheLastLineAlone() {
    try {
      AutomixPlanner.specialEffects = true
      var stunts = 0
      // The next song singing at once too: the stunt brings it in, over no more of the line.
      for (d in 0 until 120) {
        val p = plan(song(90f, 10_000, 182_000, 200_000 + d % 60 * 700L), song(88f + d % 12, if (d < 60) 12_000 else 3_000, 190_000, 200_000 + d * 1_000L))
        if (p.crossmix == null || p.lineEndsAt == 0f) continue
        stunts++
        val sung = (p.lineEndsAt - p.bassSwapAt) * p.overlapMs + p.crossmix!!.spoilsBeats * p.beatFraction * p.overlapMs
        assertTrue("${p.reason}: $sung ms", sung <= 210 || p.crossmix!!.spoilsBeats == 0f)
      }
      assertTrue("$stunts", stunts > 0)
    } finally {
      AutomixPlanner.specialEffects = false
    }
  }

  /** Two songs with no voice: the change falls where a part ends, not in the middle of one. */
  @Test
  fun withoutAVoiceTheSwitchIsWhereAPartEnds() {
    val parts = listOf(0L to 60_000L, 60_000L to 92_203L, 92_203L to 118_526L, 118_526L to 126_781L)
      .map { (a, b) -> echo.music.iad1tya.playback.audio.SongStructure.Part(a, b, 50) }
    val beatless = song(72.94f, null, null, 126_781).copy(parts = parts, lastSoundMs = 120_163, confidence = 0.9f)
    val p = AutomixPlanner.plan(beatless, song(84f, null, null, 168_344), positionMs = 20_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    val swap = p.triggerMs + p.bassSwapAt.toDouble() * p.overlapMs
    assertTrue("${p.reason}: $swap", parts.any { abs(it.endMs - swap) <= 900 })
  }

  /** "Paradiso" -> "Bull Terrier": 72 and 80 bpm, its drums in from 12.8 s and its first line at 22.5 s. */
  @Test
  fun twoBeatsThatCannotLockAreNotLongTogetherBeforeTheSwitchEither() {
    val paradiso = song(71.98f, 14_507, 159_937, 191_161).copy(lastSoundMs = 186_573)
    val bullTerrier = bullTerrier.copy(bpm = 80f)
    fun before(next: Track) = AutomixPlanner.plan(paradiso, next, positionMs = 0, fadeMs = 8_000, tailRoomMs = 7_000, length = Length.LONG)!!
      .let { assertTrue(it.reason, it.underwater); it.bassSwapAt * it.overlapMs }
    assertTrue("${before(bullTerrier)}", before(bullTerrier) <= 13_000f)
    // Drums that come in just before the line: the opening without them is heard for as long as asked.
    assertTrue("${before(bullTerrier.copy(drumsInMs = 18_000))}", before(bullTerrier.copy(drumsInMs = 18_000)) >= 14_000f)
  }

  /** How long (ms) two beats out of time are both plainly heard. */
  private fun beatsTogether(p: AutomixPlanner.Plan, next: Track): Float {
    val from = next.drumsInMs ?: 0L
    return (0..2_000).count { i ->
      val m = AutomixPlanner.underwaterMix(p, i / 2_000f)
      p.incomingStartMs + i / 2_000f * p.overlapMs >= from && m.outGain > 0.2f && m.inGain > 0.2f
    } / 2_000f * p.overlapMs
  }

  /** Whatever the pair, its tempos and what is known of it: two beats out of time meet for a moment only. */
  @Test
  fun twoBeatsOutOfTimeAreNeverHeardTogetherForLong() {
    val outs = listOf(out, song(70f, 10_000, 160_000), song(128f, null, null))
    val nexts = listOf(0L, 6_000L, 12_800L, 24_000L, null).flatMap { d -> listOf(75f, 101f, 120f, 174f).map { song(it, 22_500, 190_000).copy(drumsInMs = d) } } +
      song(125f, null, null).copy(drumsInMs = 1_000)
    for (a in outs) for (b in nexts) for (l in Length.entries) {
      val p = AutomixPlanner.plan(a, b, positionMs = 0, fadeMs = 8_000, tailRoomMs = 7_000, length = l)!!
      for (q in listOfNotNull(p.takeIf { it.style == Style.SMOOTH }, p.instead)) {
        assertTrue(q.reason, q.clashes)
        assertTrue("${a.bpm} ${b.bpm} drums ${b.drumsInMs}: ${beatsTogether(q, b)} ms, ${q.reason}", beatsTogether(q, b) <= 3_600f)
      }
    }
  }

  /** What is planned in time has a hand-over of its own for when the beats do not hold, starting no earlier. */
  @Test
  fun aPlanInTimeHasOneOutOfTimeToFallBackOn() {
    val p = plan(out, near)
    assertEquals(Style.BEAT_MATCH, p.style)
    assertTrue(p.instead!!.style == Style.SMOOTH && p.instead!!.clashes && p.instead!!.triggerMs >= p.triggerMs)
  }

  /** 6 % is how much the outgoing song is played faster, not its tempo over the next one's: planner and renderer count it the same way. */
  @Test
  fun aTempoJustOverTheLimitIsNotPlannedInTime() {
    val a = song(70.03f, 10_000, 160_000)
    assertEquals(Style.SMOOTH, plan(a, song(74.30f, 13_400, 190_000)).style)
    assertEquals(Style.BEAT_MATCH, plan(a, song(74.15f, 13_400, 190_000)).style)
  }

  /** A seek before the blend changes nothing in it: the render already made is still the one to play. */
  @Test
  fun thePlanIsTheSameWhereverTheListenerIs() {
    for (next in listOf(near, far, song(140f, 9_000, 190_000))) {
      fun at(ms: Long) = AutomixPlanner.plan(out, next, positionMs = ms, fadeMs = 8_000, tailRoomMs = 7_000)!!
      val first = at(0)
      for (ms in listOf(20_000L, 90_000L, first.triggerMs - 6_000)) assertEquals(first, at(ms))
    }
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

  /** A dance song at 120 bpm, bars of 2 s from 0: its last drop from [dropAt] to [dropEnd], sung to where the drop comes in. */
  private fun dance(dropAt: Long, dropEnd: Long, durationMs: Long): Track {
    fun sec(k: SongStructure.Kind, a: Long, b: Long, e: Int) = SongStructure.Section(a, b, k, e)
    return Track(
      bpm = 120f, confidence = 0.9f, firstBeatOffsetMs = 0, durationMs = durationMs, downbeatOffsetMs = 0, headAnchorMs = 0, tailAnchorMs = 0,
      firstSoundMs = 0, lastSoundMs = durationMs - 50, firstVocalMs = 10_000, lastVocalMs = dropAt + 200,
      sections = listOf(sec(SongStructure.Kind.INTRO, 0, 32_000, 40), sec(SongStructure.Kind.BODY, 32_000, dropAt, 80), sec(SongStructure.Kind.DROP, dropAt, dropEnd, 95)) +
        if (dropEnd < durationMs) listOf(sec(SongStructure.Kind.OUTRO, dropEnd, durationMs, 40)) else emptyList(),
      parts = listOf(SongStructure.Part(0, 32_000, 10), SongStructure.Part(32_000, dropAt, 20), SongStructure.Part(dropAt, durationMs, 70)),
    )
  }

  private fun landOut(p: AutomixPlanner.Plan) = p.triggerMs + p.bassSwapAt.toDouble() * p.overlapMs

  /** The last drop ends 3 s before the song: the change was on its first beat, the whole build with no release. */
  @Test
  fun theLastDropIsHeardOutHoweverNearTheEnd() {
    for (end in listOf(177_500L, 179_000L, 190_000L)) {
      val out = dance(160_000, 176_000, end)
      assertTrue(out.dance)
      val p = plan(out, song(118f, 15_000, 190_000))
      assertTrue("$end ${landOut(p)} ${p.reason}", landOut(p) >= 175_300)
      // And the next song not under it but for its last two bars.
      assertTrue("$end ${p.triggerMs} ${p.reason}", p.triggerMs + p.heardFrom * p.overlapMs >= 176_000 - 2 * 4 * out.periodMs - 700)
      assertTrue(AutomixPlanner.underwaterMix(p, p.heardFrom * 0.98f).let { it.inGain == 0f && it.outGain == 1f && it.outBassCut == 0f })
    }
  }

  /** With room for the blend after the drop, it is heard out and left at its end. */
  @Test
  fun aDropWithRoomAfterItIsHeardOut() {
    val p = plan(dance(140_000, 172_000, 200_000), song(118f, 15_000, 190_000))
    assertTrue("${p.reason} ${landOut(p)}", landOut(p) > 171_000)
  }

  /** The last line runs 3 s into the outro: the change was on the outro's first bar, its last words gone. */
  @Test
  fun theSongsLastLineIsWaitedFor() {
    val bar = 2_000L
    fun sec(k: SongStructure.Kind, a: Long, b: Long, e: Int) = SongStructure.Section(a, b, k, e)
    val out = song(120f, 10_000, 163_000, 176_000).copy(
      firstBeatOffsetMs = 0, downbeatOffsetMs = 0, headAnchorMs = 0, tailAnchorMs = 0,
      sections = listOf(sec(SongStructure.Kind.INTRO, 0, 16 * bar, 40), sec(SongStructure.Kind.BODY, 16 * bar, 160_000, 80), sec(SongStructure.Kind.OUTRO, 160_000, 176_000, 40)),
      parts = listOf(SongStructure.Part(0, 16 * bar, 10), SongStructure.Part(16 * bar, 160_000, 60), SongStructure.Part(160_000, 176_000, 20)),
      // One long line, no pause heard in it, and nothing after it.
      tailVoices = SongStructure.Voices(86_000, listOf(90_000L..163_000L)),
    )
    for (next in listOf(near, far)) {
      val p = plan(out, next)
      assertTrue("${p.reason} ${landOut(p)}", landOut(p) >= 162_800 && landOut(p) <= 168_500)
    }
  }

  /** Sung to a second from its end, heard as one block with no pause: the switch was on the outro's first bar, 2 s of words lost. */
  @Test
  fun withSecondsLeftTheSongIsPlayedToItsLastWord() {
    val bar = 2_000L
    fun sec(k: SongStructure.Kind, a: Long, b: Long, e: Int) = SongStructure.Section(a, b, k, e)
    val out = song(120f, 10_000, 162_200, 169_000).copy(
      firstBeatOffsetMs = 0, downbeatOffsetMs = 0, headAnchorMs = 0, tailAnchorMs = 0, lastSoundMs = 163_200,
      sections = listOf(sec(SongStructure.Kind.INTRO, 0, 16 * bar, 40), sec(SongStructure.Kind.BODY, 16 * bar, 160_000, 80), sec(SongStructure.Kind.OUTRO, 160_000, 169_000, 40)),
      parts = listOf(SongStructure.Part(0, 16 * bar, 10), SongStructure.Part(16 * bar, 160_000, 60), SongStructure.Part(160_000, 169_000, 20)),
      tailVoices = SongStructure.Voices(79_000, listOf(79_000L..87_000L, 87_400L..162_200L)),
    )
    for (next in listOf(near, far)) {
      val p = plan(out, next)
      assertTrue("${p.reason} ${landOut(p)}", landOut(p) >= 162_000 && landOut(p) <= 163_300)
    }
  }
}
