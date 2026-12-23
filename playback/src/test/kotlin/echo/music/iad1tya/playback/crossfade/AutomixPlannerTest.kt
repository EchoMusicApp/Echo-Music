package echo.music.iad1tya.playback.crossfade

import echo.music.iad1tya.playback.crossfade.AutomixPlanner.Style
import echo.music.iad1tya.playback.crossfade.AutomixPlanner.Track
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomixPlannerTest {

  /** 120 BPM: a beat is 500 ms, a bar 2 s; bars start at 250 + k * 2000. */
  private fun track(
    bpm: Float = 120f,
    durationMs: Long = 200_000,
    mixIn: Long? = 8_250,
    mixOut: Long? = 182_250,
    lastSound: Long? = 198_000,
    firstSound: Long? = 0,
    confidence: Float = 0.8f,
    anchor: Long = 250,
    trusted: Boolean = true,
  ) =
    Track(
      bpm = bpm,
      confidence = confidence,
      firstBeatOffsetMs = anchor,
      durationMs = durationMs,
      downbeatOffsetMs = anchor,
      headAnchorMs = anchor,
      tailAnchorMs = anchor,
      mixInMs = mixIn,
      mixOutMs = mixOut,
      firstSoundMs = firstSound,
      lastSoundMs = lastSound,
      gridTrusted = trusted,
    )

  private fun assertOnGrid(ms: Long, anchor: Double, period: Double, tolerance: Double = 2.0) {
    val off = (((ms - anchor) % period) + period) % period
    assertTrue("$ms is ${minOf(off, period - off)} ms off the grid", minOf(off, period - off) <= tolerance)
  }

  @Test
  fun closeTemposBeatMatchForSixteenBarsWhereTheSongAllowsIt() {
    // A long outro holds the 16 bars the bench's previews ran: here the outro is 17 s, so the blend
    // is placed from the end back instead of from the outro's start (it used to drop in for the
    // last two bars).
    val long = track(durationMs = 240_000, mixOut = 200_250, lastSound = 238_000, confidence = 0.95f)
    val plan =
      AutomixPlanner.plan(long, track(bpm = 124f, confidence = 0.95f), positionMs = 60_000, fadeMs = 5_000)!!
    assertEquals(Style.BEAT_MATCH, plan.style)
    assertEquals(120f / 124f, plan.incomingSpeed, 0.0001f)
    assertEquals(32_000L, plan.overlapMs)
    assertOnGrid(plan.triggerMs, 250.0, 2_000.0)
    assertTrue(plan.triggerMs + plan.overlapMs <= 239_700)
  }

  @Test
  fun incomingIntroPlaysUnderTheOutroAndItsBodyArrivesOnTheCue() {
    val incoming = track(bpm = 120f, mixIn = 26_250)
    val plan = AutomixPlanner.plan(track(), incoming, positionMs = 60_000, fadeMs = 5_000)!!
    assertEquals(Style.BEAT_MATCH, plan.style)
    // At speed 1 the incoming body (26.25 s) lands on the cue, where the next song takes over.
    assertEquals(26_250L - (plan.overlapMs * plan.bassSwapAt).toLong(), plan.incomingStartMs)
    assertOnGrid(plan.incomingStartMs, 250.0, 2000.0)
  }

  @Test
  fun beatsLineUpThroughTheWholeBlend() {
    val out = track(bpm = 126f, anchor = 410, mixOut = null, lastSound = 199_500)
    val incoming = track(bpm = 122f, anchor = 95, mixIn = 15_833)
    val plan = AutomixPlanner.plan(out, incoming, positionMs = 30_000, fadeMs = 5_000)!!
    assertEquals(Style.BEAT_MATCH, plan.style)
    val outBar = 60_000.0 / 126 * 4
    val inBar = 60_000.0 / 122 * 4
    assertOnGrid(plan.triggerMs, 410.0, outBar, 1.0)
    assertOnGrid(plan.incomingStartMs, 95.0, inBar, 1.0)
    // At every outgoing beat of the blend the incoming song is on a beat too.
    var t = 0.0
    while (t <= plan.overlapMs) {
      val inPos = plan.incomingStartMs + t * plan.incomingSpeed
      assertOnGrid(inPos.toLong(), 95.0, 60_000.0 / 122, 2.0)
      t += 60_000.0 / 126
    }
  }

  @Test
  fun noOutroMeansTheLatestWholeBlendBeforeTheEnd() {
    val plan =
      AutomixPlanner.plan(track(mixOut = null), track(), positionMs = 60_000, fadeMs = 5_000)!!
    assertEquals(Style.BEAT_MATCH, plan.style)
    assertTrue(plan.triggerMs + plan.overlapMs <= 198_000)
    assertTrue(plan.triggerMs + plan.overlapMs > 198_000 - 2_000)
    assertOnGrid(plan.triggerMs, 250.0, 2000.0)
  }

  @Test
  fun farTemposGetYumasPlainFadeEachAtItsOwnTempo() {
    // A quarter apart: no stretch, no filters, YumaPlayer's 9 s equal-power fade (family C).
    val plan = AutomixPlanner.plan(track(), track(bpm = 90f), positionMs = 60_000, fadeMs = 6_000)!!
    assertEquals(Style.SMOOTH, plan.style)
    assertEquals(1f, plan.incomingSpeed)
    assertTrue(plan.reason, plan.fade)
    val mid = AutomixPlanner.mixAt(plan, 0.5f)
    assertEquals(0f, mid.outLowPass, 0f)
    assertEquals(0f, mid.outBassCut, 0f)
  }

  @Test
  fun temposApartFadeInTheLast30Seconds() {
    // YumaPlayer's plain fade: 9 s, within the last 30 s of the music, the player's room kept.
    val out = outgoingWithSections()
    val incoming = track(bpm = 76f, mixIn = 15_000, durationMs = 240_000)
    val plan = AutomixPlanner.plan(out, incoming, 60_000, 6_000)!!
    assertTrue(plan.reason, plan.fade)
    assertEquals(9_000L, plan.overlapMs)
    assertTrue("${plan.triggerMs}", plan.triggerMs >= out.audibleEndMs - 30_000 - 1)
    assertTrue("${plan.triggerMs}", plan.triggerMs + plan.overlapMs <= out.audibleEndMs)
  }

  @Test
  fun theFadesMidDuckLowersTheInPhasePeak() {
    // YumaPlayer's OutgoingMidDuckTest: the two in phase stay at or under 1.25 (1.41 unducked).
    for (i in 0..1000) {
      val m = AutomixPlanner.fadeMix(i / 1000f)
      assertTrue("p=${i / 1000f}", m.outGain + m.inGain <= 1.25f)
    }
    assertEquals(1f, AutomixPlanner.fadeMix(0f).outGain, 1e-4f)
    assertEquals(1f, AutomixPlanner.fadeMix(1f).inGain, 1e-4f)
  }

  @Test
  fun octaveTemposStillMatch() {
    val plan = AutomixPlanner.plan(track(bpm = 140f), track(bpm = 71f), 60_000, 5_000)!!
    assertEquals(Style.BEAT_MATCH, plan.style)
    assertEquals(140f / 142f, plan.incomingSpeed, 0.0001f)
  }

  @Test
  fun weakBeatOrUnmeasuredGridGoesSmooth() {
    assertEquals(
      Style.SMOOTH,
      AutomixPlanner.plan(track(), track(confidence = 0.1f), 60_000, 5_000)!!.style,
    )
    assertEquals(
      Style.SMOOTH,
      AutomixPlanner.plan(track(), track(trusted = false), 60_000, 5_000)!!.style,
    )
  }

  @Test
  fun smoothSkipsTrailingAndLeadingSilence() {
    val out = track(confidence = 0f, mixOut = null, lastSound = 190_000)
    val plan = AutomixPlanner.plan(out, track(firstSound = 1_200), 60_000, 5_000)!!
    assertEquals(Style.SMOOTH, plan.style)
    assertEquals(185_000L, plan.triggerMs)
    assertEquals(1_200L, plan.incomingStartMs)
  }

  @Test
  fun lateReplanShrinksTheBlendInWholeBars() {
    val plan = AutomixPlanner.plan(track(), track(), positionMs = 187_000, fadeMs = 5_000)!!
    assertEquals(Style.BEAT_MATCH, plan.style)
    assertTrue("trigger ${plan.triggerMs}", plan.triggerMs >= 188_000)
    assertTrue(plan.triggerMs + plan.overlapMs <= 199_700)
    // Whole bars, and never shorter than four of them: a shorter "blend" is a snatch.
    assertEquals(0.0, (plan.overlapMs / 2000.0) % 1.0, 0.001)
    assertTrue("${plan.overlapMs}", plan.overlapMs >= 8_000)
    // Tighter than that and there is no blend to place: the cut or the plain crossfade says it.
    assertNull(AutomixPlanner.plan(track(), track(), positionMs = 194_000, fadeMs = 5_000))
  }

  @Test
  fun tooLateForAnything() {
    assertNull(AutomixPlanner.plan(track(), track(), positionMs = 198_800, fadeMs = 5_000))
  }

  @Test
  fun aSeekIntoTheLastSecondsGetsNoFilteredBlend() {
    // Tempos far apart: only a filtered fade can be planned, and it starts at an arbitrary point of
    // the phrase. Landing in its last seconds (a seek) and mixing right there sounded out of tempo,
    // so nothing is planned and the song gets the plain crossfade.
    assertNull(
      AutomixPlanner.plan(track(bpm = 90f), track(), positionMs = 191_000, fadeMs = 5_000),
    )
    // The same pair, planned with room before the end, blends as usual.
    assertEquals(
      Style.SMOOTH,
      AutomixPlanner.plan(track(bpm = 90f), track(), 60_000, 5_000)!!.style,
    )
  }

  @Test
  fun clashingKeysKeepTheLongBlendWithTheNextSongThinUntilTheSwap() {
    val a = track(mixOut = 166_250).copy(keyPitchClass = 0, keyIsMinor = false) // C
    val b = track(mixIn = 18_250).copy(keyPitchClass = 6, keyIsMinor = false) // F#
    assertFalse(AutomixPlanner.keysCompatible(a, b)!!)
    val plan = AutomixPlanner.plan(a, b, 60_000, 5_000)!!
    assertTrue("${plan.overlapMs}", plan.overlapMs >= 16_000)
    assertTrue(AutomixPlanner.mixAt(plan, 0.2f).inBassCut > 0.99f)
    // A minor and C major are relative keys.
    assertTrue(
      AutomixPlanner.keysCompatible(
        a,
        track().copy(keyPitchClass = 9, keyIsMinor = true),
      )!!
    )
  }

  @Test
  fun djMixSwapsBassOnABarAndKeepsLoudnessInCheck() {
    val plan = AutomixPlanner.plan(track(), track(), 60_000, 5_000)!!
    val beats = Math.round(plan.overlapMs / 500.0)
    assertEquals(0.0, (plan.bassSwapAt * beats / 4.0) % 1.0, 0.001)
    val start = AutomixPlanner.mixAt(plan, 0f)
    assertEquals(1f, start.outGain, 0.001f)
    assertEquals(0f, start.inGain, 0.001f)
    assertEquals(1f, start.inBassCut, 0.001f)
    assertEquals(0f, start.outBassCut, 0.001f)
    val end = AutomixPlanner.mixAt(plan, 1f)
    // The outgoing song ends the blend on its floor (no bass), the next one whole.
    assertEquals(plan.tailFill, end.outGain, 0.001f)
    assertEquals(1f, end.inGain, 0.001f)
    assertEquals(0f, end.inBassCut, 0.001f)
    assertEquals(1f, end.outBassCut, 0.001f)
    for (i in 0..100) {
      val p = i / 100f
      val m = AutomixPlanner.mixAt(plan, p)
      // One bassline at a time: their crossover is equal-power, never two at full.
      val outBass = m.outGain * (1 - m.outBassCut)
      val inBass = m.inGain * (1 - m.inBassCut)
      assertTrue("both basslines at $p: $outBass + $inBass", outBass * outBass + inBass * inBass <= 1.05f)
      assertTrue("level hole at $p", m.outGain + m.inGain >= 0.9f)
    }
  }

  @Test
  fun sixMinuteSongNeverMixesOutMidSong() {
    // A file cut short at 3:02 once made the analysis think the song ended there.
    val out = track(durationMs = 360_000, mixOut = 180_250, lastSound = 182_000)
    for (incoming in listOf(track(), track(bpm = 90f), null)) {
      val plan = AutomixPlanner.plan(out, incoming, positionMs = 30_000, fadeMs = 6_000)!!
      assertTrue("${plan.style} at ${plan.triggerMs}", plan.triggerMs >= 300_000)
      assertTrue(plan.triggerMs + plan.overlapMs <= 359_700)
    }
    // A real outro in the last minute is used: the blend starts on it (12 bars there, whatever the
    // room left before the stream ends).
    val real = AutomixPlanner.plan(track(durationMs = 360_000, mixOut = 330_250, lastSound = 358_000), track(), 30_000, 6_000)!!
    assertEquals(330_250L, real.triggerMs)
    assertTrue(real.triggerMs + real.overlapMs <= 359_700)
  }

  @Test
  fun shortSongKeepsItsLastQuarterRule() {
    val out = track(durationMs = 120_000, mixOut = 40_250, lastSound = 118_000)
    val plan = AutomixPlanner.plan(out, track(), positionMs = 10_000, fadeMs = 5_000)!!
    // Never mid-song: the blend starts in the last third at the earliest, whatever its length.
    assertTrue("trigger at ${plan.triggerMs}", plan.triggerMs >= 80_000)
    assertTrue(plan.triggerMs + plan.overlapMs <= 119_700)
  }

  @Test
  fun theNextSongComesInLayersAndIsWholeByTheCue() {
    val long = AutomixPlanner.plan(track(), track(), 60_000, 5_000)!!
    // No voices known: the cue halfway, on a bar.
    assertEquals(16f / 32f, long.bassSwapAt, 0.0001f)
    // Its mids first, thin (high-passed); its bass not before bar 3.
    val early = AutomixPlanner.mixAt(long, 0.15f)
    assertTrue("${early.inGain}", early.inGain > 0.1f)
    assertTrue(early.inHighPass > 0.5f)
    assertEquals(1f, early.inBassCut, 0.001f)
    // Whole by the cue (bar 4 and a bit).
    val after = AutomixPlanner.mixAt(long, 0.55f)
    assertEquals(1f, after.inGain, 0.01f)
    assertEquals(0f, after.inHighPass, 0.01f)
    assertEquals(0f, after.inBassCut, 0.01f)
    // The outgoing highs dulled in the second half, open again by the end.
    assertTrue(AutomixPlanner.mixAt(long, 0.7f).outLowPass > 0.3f)
    assertEquals(0f, AutomixPlanner.mixAt(long, 1f).outLowPass, 0.01f)
  }

  @Test
  fun theBlendPullsTheLowsOutAtTheCueAndLeavesTheTailAsAir() {
    val plan = AutomixPlanner.plan(track(), track(), 60_000, 5_000)!!
    val cue = plan.bassSwapAt
    // A DJ's hand-over: for half a beat either side of the cue the lows of both songs are pulled
    // out, so the next song's drop lands with the bass to itself.
    val atCue = AutomixPlanner.mixAt(plan, cue)
    assertTrue("out ${atCue.outBassCut}, in ${atCue.inBassCut}", atCue.outBassCut > 0.5f)
    assertTrue("out ${atCue.outBassCut}, in ${atCue.inBassCut}", atCue.inBassCut > 0.5f)
    // Well before the cue the outgoing song's bass is whole.
    assertEquals(0f, AutomixPlanner.mixAt(plan, cue - 0.15f).outBassCut, 0.01f)
    // No echo on a blend: its repeats ring over the next song's first bars and read as out of time.
    assertEquals(0f, AutomixPlanner.mixAt(plan, cue - 0.15f).outEcho, 0f)
    // After the cue what is left of it is air, above the next song's body.
    assertEquals(0f, AutomixPlanner.mixAt(plan, 0.3f).outHighPass, 0.01f)
    assertTrue(AutomixPlanner.mixAt(plan, 0.85f).outHighPass > 0.1f)
  }

  @Test
  fun aLongOutroGetsASixteenBarBlend() {
    // A DJ rides a long outro out: 16 bars when they fit before the stream ends, on solid grids.
    val out = track(durationMs = 240_000, mixOut = 200_250, lastSound = 238_000, confidence = 0.95f)
    val plan = AutomixPlanner.plan(out, track(confidence = 0.95f), 60_000, 5_000)!!
    assertEquals(Style.BEAT_MATCH, plan.style)
    assertEquals(200_250L, plan.triggerMs)
    assertEquals(32_000L, plan.overlapMs)
    assertTrue(plan.reason, plan.reason.contains("64 beats"))
    // The same pair on grids measured with less confidence keeps half of it: held against each
    // other for the blend's whole length, two inexact tempos drift apart by the end.
    val unsure = AutomixPlanner.plan(out.copy(confidence = 0.8f), track(confidence = 0.8f), 60_000, 5_000)!!
    assertEquals(16_000L, unsure.overlapMs)
    // A shorter song keeps a shorter blend: the same bars do not fit in it.
    val short = track(durationMs = 80_000, mixOut = null, lastSound = 78_000, confidence = 0.95f)
    val shorter = AutomixPlanner.plan(short, track(confidence = 0.95f), 10_000, 5_000)!!
    assertTrue("${shorter.overlapMs} vs ${plan.overlapMs}", shorter.overlapMs < plan.overlapMs)
    assertTrue("${shorter.overlapMs}", shorter.overlapMs >= 16_000)
    // A beat too uncertain for a blend is not blended: no beat is claimed, a filtered fade is
    // placed instead (and the echo out or the cut may win in choose()).
    assertEquals(
      Style.SMOOTH,
      AutomixPlanner.plan(out.copy(confidence = 0.3f), track(confidence = 0.3f), 60_000, 5_000)!!.style,
    )
  }

  @Test
  fun theCueComesAfterTheOutgoingSongsLastLine() {
    val out = track().copy(lastVocalMs = 177_000)
    val plan = AutomixPlanner.plan(out, track(), 60_000, 5_000)!!
    val cueMs = plan.triggerMs + plan.overlapMs * plan.bassSwapAt
    assertTrue("cue at $cueMs", cueMs >= 177_000)
    assertEquals(0.0, (plan.bassSwapAt * Math.round(plan.overlapMs / 500.0) / 4.0) % 1.0, 0.001)
  }

  @Test
  fun withoutBeatSyncTwoBeatSongsGetThePlainFadeOnABar() {
    val plan =
      AutomixPlanner.plan(track(), track(bpm = 122f), positionMs = 60_000, fadeMs = 5_000, beatSync = false)!!
    // Not synced: YumaPlayer's 9 s fade (family C), each at its own tempo.
    assertTrue(plan.reason, plan.fade)
    assertEquals(1f, plan.incomingSpeed, 0f)
    // In the last 30 s, on a bar, and over before the song ends.
    assertOnGrid(plan.triggerMs, 250.0, 2_000.0)
    assertTrue("${plan.triggerMs}", plan.triggerMs >= 198_000 - 30_000)
    assertTrue(plan.triggerMs + plan.overlapMs <= 199_700)
    // A ballad keeps the user's fade, unfiltered.
    val ballad =
      AutomixPlanner.plan(track(confidence = 0f), track(), 60_000, 5_000, beatSync = false)!!
    assertEquals(5_000L, ballad.overlapMs)
    assertFalse(ballad.filters)
  }

  @Test
  fun aSongIsNeverStartedHalfwayThrough() {
    // A 6-minute next song whose analysis put the end of its intro 3 minutes in.
    val next = track(durationMs = 360_000, mixIn = 180_250, firstSound = 0)
    val plan = AutomixPlanner.plan(track(), next, positionMs = 60_000, fadeMs = 5_000)!!
    assertTrue("starts at ${plan.incomingStartMs}", plan.incomingStartMs <= AutomixPlanner.MAX_MIX_IN_MS)
    // Same for a first sound far in.
    val late = track(durationMs = 360_000, mixIn = null, firstSound = 200_000)
    val p2 = AutomixPlanner.plan(track(), late, positionMs = 60_000, fadeMs = 5_000)!!
    assertTrue("starts at ${p2.incomingStartMs}", p2.incomingStartMs <= AutomixPlanner.MAX_MIX_IN_MS)
    // And the 6-minute song itself is not left at 3 minutes.
    val six = track(durationMs = 360_000, mixOut = 180_250, lastSound = 358_000)
    val p3 = AutomixPlanner.plan(six, track(), positionMs = 60_000, fadeMs = 5_000)!!
    assertTrue("leaves at ${p3.triggerMs}", p3.triggerMs >= 300_000)
  }

  @Test
  fun balladsStayClean() {
    // Two songs with no beat: the plain fade, no filters.
    val ballad = AutomixPlanner.plan(track(confidence = 0f), track(confidence = 0f), 60_000, 6_000)!!
    assertFalse(ballad.filters)
    assertEquals(0f, AutomixPlanner.mixAt(ballad, 0.9f).outLowPass, 0f)
  }

  @Test
  fun bestNextIsMovedUpOnlyWhenClearlyBetter() {
    val out = track(bpm = 124f).copy(keyPitchClass = 9, keyIsMinor = true) // A minor
    val far = track(bpm = 92f)
    val close = track(bpm = 125f).copy(keyPitchClass = 0, keyIsMinor = false) // C major
    // The next one only crossfades; the third beat-matches in a relative key.
    assertEquals(2, AutomixPlanner.pickBestNext(out, listOf(far, null, close, far)))
    // A relative key over a slightly closer tempo is a better mix: it is moved up.
    assertEquals(1, AutomixPlanner.pickBestNext(out, listOf(track(bpm = 122f), close)))
    // Nothing better: kept.
    assertNull(AutomixPlanner.pickBestNext(out, listOf(far, null, far)))
  }

  @Test
  fun aCloseTempoBeatsACompatibleKeyFarInTheStretch() {
    // The phone's techno queue: 139 bpm out; 147 bpm in a compatible key was moved up over three
    // songs at 138-140 bpm, and the pair could not be beat-matched.
    val out = track(bpm = 139f, confidence = 0.62f).copy(keyPitchClass = 9, keyIsMinor = true)
    val farKey = track(bpm = 147f).copy(keyPitchClass = 0, keyIsMinor = false)
    val close = track(bpm = 138f).copy(keyPitchClass = 3, keyIsMinor = false)
    // One of the two 0.7 % away, never the one 5.9 % away.
    val picked = AutomixPlanner.pickBestNext(out, listOf(track(bpm = 100f), farKey, close, track(bpm = 140f).copy(keyPitchClass = 3, keyIsMinor = false)))
    assertTrue(picked == 2 || picked == 3)
    // Past the renderer's stretch (8 % apart): never ahead of a song it can beat-match.
    assertEquals(0, AutomixPlanner.mixTier(out, track(bpm = 151f)))
    assertEquals(2, AutomixPlanner.mixTier(out, close))
  }

  /** "Paradiso" -> "Bull Terrier": chosen as a match on a tempo nobody had found, or too far for a voice. */
  @Test
  fun aSongThatCannotBeLockedIsNoMatch() {
    val out = track(bpm = 72f).copy(lastVocalMs = 195_000)
    val sung = { bpm: Float, conf: Float -> track(bpm = bpm, confidence = conf).copy(firstVocalMs = 10_000) }
    assertEquals(0, AutomixPlanner.mixTier(out, sung(149.75f, 0.22f)))
    assertEquals(0, AutomixPlanner.mixTier(out, sung(75f, 0.9f)))
    assertTrue(AutomixPlanner.mixTier(out, sung(73f, 0.9f)) > 0)
    // The one that locks goes first, wherever it is in the queue.
    assertEquals(2, AutomixPlanner.pickBestNext(out, listOf(sung(149.75f, 0.22f), sung(75f, 0.9f), sung(73f, 0.9f))))
  }

  @Test
  fun twoVoicesAreNeverLaidOverEachOther() {
    // The outgoing song sings until 188 s: the blend's swap (after which it fades) comes after.
    val singer = track(mixOut = 166_250).copy(lastVocalMs = 188_000)
    val plan = AutomixPlanner.plan(singer, track(), 60_000, 5_000)!!
    val swapMs = plan.triggerMs + plan.bassSwapAt * plan.overlapMs
    assertTrue("swap at $swapMs before the last line", swapMs >= 188_000 - 1)
    // The next song's first line comes once it has taken over, not under the outgoing one.
    val next = track(mixIn = 30_250).copy(firstVocalMs = 12_000)
    val p2 = AutomixPlanner.plan(track(), next, 60_000, 5_000)!!
    val takenOver = p2.incomingStartMs + p2.bassSwapAt * p2.overlapMs * p2.incomingSpeed
    // (on the bar the line opens: its first word may be a pickup, up to a beat before it)
    assertTrue("its first line at 12 s, it takes over at $takenOver", takenOver <= 12_000 + next.periodMs)
  }

  /** A song whose shape the analysis found: intro, body, outro. */
  private fun outgoingWithSections() =
    track().copy(
      sections =
        listOf(
          echo.music.iad1tya.playback.audio.SongStructure.Section(
            0,
            60_000,
            echo.music.iad1tya.playback.audio.SongStructure.Kind.INTRO,
            40,
          ),
          echo.music.iad1tya.playback.audio.SongStructure.Section(
            60_000,
            160_000,
            echo.music.iad1tya.playback.audio.SongStructure.Kind.BODY,
            90,
          ),
          echo.music.iad1tya.playback.audio.SongStructure.Section(
            160_000,
            195_000,
            echo.music.iad1tya.playback.audio.SongStructure.Kind.OUTRO,
            30,
          ),
        ),
    )

  @Test
  fun aCutStartsANextSongWithNoDropAtItsIntrosEnd() {
    val plan =
      AutomixPlanner.plan(
        outgoingWithSections(),
        // An intro end within 32 beats of its first sound: entered there (one further in is a song
        // not built for DJs, entered from its first bar).
        track(bpm = 120f, mixIn = 14_250, mixOut = null),
        60_000,
        5_000,
        force = Style.CUT,
      )!!
    assertEquals(Style.CUT, plan.style)
    assertEquals(14_250.0, plan.incomingStartMs.toDouble(), 2_000.0)
  }

  @Test
  fun aNextSongNotAnalyzedGetsAFadeThatIsHeard() {
    val plan = AutomixPlanner.plan(track(), null, 60_000, 5_000)!!
    assertEquals(Style.SMOOTH, plan.style)
    assertEquals(AutomixPlanner.UNKNOWN_NEXT_FADE_MS.toDouble(), plan.overlapMs.toDouble(), 1.0)
    assertTrue(plan.filters)
  }

  @Test
  fun aManualStyleIsNotReplacedByAnAutomaticOne() {
    for (next in listOf(track(), track(bpm = 90f))) {
      for (flavour in AutomixPlanner.Flavour.entries - AutomixPlanner.Flavour.NONE) {
        val plan = AutomixPlanner.planStyled(track(), next, 60_000, 5_000, flavour, 32)!!
        assertEquals(flavour, plan.flavour)
        assertTrue(plan.reason, !plan.underwater && !plan.fade && !plan.club && plan.crossmix == null)
        assertTrue("kept by the renderer too", plan.ownCurves)
      }
    }
  }
}
