package echo.music.iad1tya.playback.crossfade

import echo.music.iad1tya.playback.audio.SongStructure
import echo.music.iad1tya.playback.audio.SongStructure.Kind
import echo.music.iad1tya.playback.audio.SongStructure.Section
import echo.music.iad1tya.playback.crossfade.AutomixPlanner.Style
import echo.music.iad1tya.playback.crossfade.AutomixPlanner.Track
import echo.music.iad1tya.playback.mix.BlendRenderer
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The transition chosen per pair from both songs' sections and voices. */
class TransitionChoiceTest {

  /** 120 BPM: a beat 500 ms, a bar 2 s, a phrase (8 bars) 16 s; bars at 250 + k * 2000. */
  private fun track(
    bpm: Float = 120f,
    durationMs: Long = 200_250,
    sections: List<Section>? = null,
    firstVocal: Long? = null,
    lastVocal: Long? = null,
    mixOut: Long? = null,
  ) =
    Track(
      bpm = bpm,
      confidence = 0.9f,
      firstBeatOffsetMs = 250,
      durationMs = durationMs,
      downbeatOffsetMs = 250,
      headAnchorMs = 250,
      tailAnchorMs = 250,
      mixOutMs = mixOut,
      firstSoundMs = 0,
      lastSoundMs = durationMs - 200,
      firstVocalMs = firstVocal,
      lastVocalMs = lastVocal,
      sections = sections,
    )

  /** A radio edit: intro 16 s, drop, body, breakdown, drop, body to a 2 s end. */
  private val radioEdit =
    listOf(
      Section(0, 16_250, Kind.INTRO, 40),
      Section(16_250, 32_250, Kind.DROP, 95),
      Section(32_250, 96_250, Kind.BODY, 90),
      Section(96_250, 128_250, Kind.BREAKDOWN, 45),
      Section(128_250, 144_250, Kind.DROP, 95),
      Section(144_250, 192_250, Kind.BODY, 92),
      Section(192_250, 200_250, Kind.OUTRO, 10),
    )

  @Test
  fun aBlendOverTheOutgoingVoiceIsMarkedForTheTighterStretch() {
    val next = track(sections = radioEdit, firstVocal = 40_000)
    val overVoice = track(sections = radioEdit, firstVocal = 20_000, lastVocal = 199_000)
    val sungPlan = AutomixPlanner.plan(overVoice, next, positionMs = 100_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    assertTrue("voice at ${sungPlan.triggerMs}: ${sungPlan.reason}", sungPlan.vocalBlend)
    // A voice that ends well before the blend does not tighten the limit: the outgoing song is
    // instrumental when it is stretched to the next song's tempo.
    val finishedVoice = track(sections = radioEdit, firstVocal = 20_000, lastVocal = 60_000)
    val instrumentalPlan = AutomixPlanner.plan(finishedVoice, next, positionMs = 100_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    assertTrue("${instrumentalPlan.triggerMs}: ${instrumentalPlan.reason}", !instrumentalPlan.vocalBlend)
    val plain = track(sections = radioEdit)
    val plainPlan = AutomixPlanner.plan(plain, next, positionMs = 100_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    assertTrue(plainPlan.reason, !plainPlan.vocalBlend)
  }

  @Test
  fun aCleanOutroStillGetsTheLongBlend() {
    val sections = radioEdit.dropLast(2) + Section(144_250, 168_250, Kind.BODY, 92) + Section(168_250, 200_250, Kind.OUTRO, 50)
    val out = track(sections = sections, lastVocal = 160_000, mixOut = 168_250)
    val next = track(sections = radioEdit, firstVocal = 40_000)
    val plan = AutomixPlanner.plan(out, next, positionMs = 100_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    assertEquals(plan.reason, Style.BEAT_MATCH, plan.style)
    assertEquals(null, plan.outLoop)
  }

  /** Smart Crossmix's manual styles: the next song's drop still lands on the planner's cue. */
  @Test
  fun everyManualStyleLandsTheDropWhereThePlannerPutIt() {
    val out = track(sections = radioEdit, lastVocal = 190_000L)
    val next = track(sections = radioEdit, firstVocal = 20_000)
    // The automatic plan's landing point: the end of a beat-matched hand-over, else its swap.
    val auto = AutomixPlanner.plan(out, next, 100_000, 8_000, tailRoomMs = 7_000)!!
    val landFrac = if (auto.dropOnCue || auto.style == Style.BEAT_MATCH) 1.0 else auto.bassSwapAt.toDouble()
    val landOut = auto.triggerMs + auto.overlapMs * landFrac
    val landIn = auto.incomingStartMs + auto.overlapMs * landFrac * auto.incomingSpeed
    val phrase = 32 * auto.overlapMs * auto.beatFraction.toDouble()
    for (flavour in AutomixPlanner.Flavour.entries.filter { it != AutomixPlanner.Flavour.NONE }) {
      val plan = AutomixPlanner.planStyled(out, next, 100_000, 8_000, flavour, 32, tailRoomMs = 7_000)!!
      assertEquals(flavour, plan.flavour)
      // On the cue both songs are where the planner lands them (a whole phrase earlier at most
      // twice, when the style's tail would not fit): the same pair of points.
      val cue = plan.overlapMs * plan.bassSwapAt.toDouble()
      val back = (landOut - (plan.triggerMs + cue)) / phrase
      assertEquals("$flavour ${plan.reason}", Math.round(back).toDouble(), back, 0.01)
      assertTrue("$flavour ${plan.reason}", Math.round(back) in 0..2)
      assertEquals("$flavour", landIn - Math.round(back) * phrase * auto.incomingSpeed, plan.incomingStartMs + cue * plan.incomingSpeed, 2.0)
      assertTrue("$flavour ends in the song", plan.triggerMs + plan.overlapMs <= 200_250 - 1_500)
      for (k in 0..100) {
        val m = AutomixPlanner.mixAt(plan, k / 100f)
        for (v in listOf(m.outGain, m.inGain, m.outBassCut, m.inBassCut, m.outHighPass, m.inHighPass, m.outMidCut, m.inMidCut, m.outTapeRate)) {
          assertTrue("$flavour at $k: $m", v.isFinite() && v >= 0f && v <= 1.2f)
        }
      }
    }
    val echo = AutomixPlanner.planStyled(out, next, 100_000, 8_000, AutomixPlanner.Flavour.ECHO_FADE, 32, tailRoomMs = 7_000)!!
    assertTrue("the echo style echoes", (0..1_000).any { AutomixPlanner.mixAt(echo, it / 1_000f).outEcho > 0f })
    // Auto is the planner's own transition.
    assertEquals(
      AutomixPlanner.plan(out, next, 100_000, 8_000, tailRoomMs = 7_000),
      AutomixPlanner.planStyled(out, next, 100_000, 8_000, AutomixPlanner.Flavour.NONE, 32, tailRoomMs = 7_000),
    )
  }

  @Test
  fun everyStyleCanBeAskedFor() {
    val out = track(sections = radioEdit, lastVocal = 176_000)
    val next = track(bpm = 122f, sections = radioEdit, firstVocal = 20_000)
    for (style in listOf(Style.BEAT_MATCH, Style.LOOP_ROLL, Style.CUT, Style.ECHO_OUT)) {
      val plan = AutomixPlanner.plan(out, next, 100_000, 8_000, tailRoomMs = 7_000, force = style)
      assertNotNull("$style", plan)
      assertEquals(style, plan!!.style)
      assertTrue("$style ends before the song: ${plan.triggerMs + plan.overlapMs}", plan.triggerMs + plan.overlapMs - (plan.outLoop?.extraMs ?: 0.0) <= 200_250)
    }
  }

  @Test
  fun aSungIncomingSongGetsTheUnderwaterHandOverEvenOverADanceOutgoing() {
    // Outgoing: a club track that does not sing. Incoming: a sung song whose sections have no drop
    // (so it is not a dance track and the pair is not a club pair), same tempo as the outgoing.
    val out = track(sections = radioEdit)
    val sungNext =
      track(
        sections = listOf(Section(0, 24_250, Kind.INTRO, 40), Section(24_250, 180_000, Kind.BODY, 90)),
        firstVocal = 9_000,
        lastVocal = 170_000,
      )
    val plan = AutomixPlanner.plan(out, sungNext, positionMs = 100_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    assertTrue("expected underwater, got ${plan.reason}", plan.underwater)
    assertTrue(plan.reason, plan.reason.startsWith("underwater"))
  }

  @Test
  fun aClubBlendNeedsSectionsOnBothSongs() {
    // The next song has no sections (no first drop to mix towards): the planner falls back to the
    // beat match placed from the outro mark instead of calling the club blend with a null section list.
    val out = track(sections = radioEdit)
    val next = track(bpm = 120f)
    val plan = AutomixPlanner.plan(out, next, positionMs = 100_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    assertEquals(false, plan.club)
    assertTrue(plan.reason, plan.reason.startsWith("beat match"))
  }

  @Test
  fun aCutNeverDropsIntoTheLastLineWhenRoundingBackToFit() {
    // The last line runs to 196.5 s and the exit would have to be after 197 s, but the outgoing
    // song's hand-over room ends at 198 s and the bar grid below it is 196.25 s (inside the line):
    // there is no room for a cut after the line, so the cut is refused rather than chopping it.
    val out =
      Track(
        bpm = 120f,
        confidence = 0.9f,
        firstBeatOffsetMs = 250,
        durationMs = 200_000,
        downbeatOffsetMs = 250,
        headAnchorMs = 250,
        tailAnchorMs = 250,
        mixOutMs = 168_250,
        firstSoundMs = 0,
        lastSoundMs = 199_800,
        lastVocalMs = 196_500,
        sections =
          listOf(
            Section(0, 16_250, Kind.INTRO, 40),
            Section(16_250, 32_250, Kind.DROP, 95),
            Section(32_250, 96_250, Kind.BODY, 90),
            Section(96_250, 128_250, Kind.BREAKDOWN, 45),
            Section(128_250, 144_250, Kind.DROP, 95),
            Section(144_250, 195_000, Kind.BODY, 92),
            Section(195_000, 200_000, Kind.OUTRO, 10),
          ),
      )
    val next = track(sections = radioEdit)
    assertEquals(null, AutomixPlanner.plan(out, next, 100_000, 8_000, tailRoomMs = 7_000, force = Style.CUT))
  }

  @Test
  fun theSectionsOfASyntheticSong() {
    // 120 BPM, 100 ms blocks: intro (no bass) 16 bars, body 32, breakdown 16, body 16, outro 8.
    val barBlocks = 20
    val plan = listOf(16 to 0, 32 to 2, 16 to 1, 16 to 2, 8 to 0)
    val low = ArrayList<Float>()
    val all = ArrayList<Float>()
    val high = ArrayList<Float>()
    for ((bars, kind) in plan) for (i in 0 until bars * barBlocks) {
      val wobble = (0.05 * sin(i * 0.7)).toFloat()
      when (kind) {
        0 -> { low += 0.02f + wobble * 0.1f; all += 0.2f + wobble; high += 0.2f }
        1 -> { low += 0.05f; all += 0.35f + wobble; high += 0.25f }
        else -> { low += 0.6f + wobble; all += 0.8f + wobble; high += 0.4f }
      }
    }
    val s = SongStructure.analyze(low.toFloatArray(), all.toFloatArray(), high.toFloatArray(), 120f, 0.0, 176_000)!!
    assertEquals(s.toString(), listOf(Kind.INTRO, Kind.DROP, Kind.BODY, Kind.BREAKDOWN, Kind.DROP, Kind.BODY, Kind.OUTRO), s.map { it.kind })
    assertEquals(32_000L, s[1].startMs)
    assertEquals(96_000L, s[3].startMs)
    assertEquals(128_000L, s[4].startMs)
    assertEquals(160_000L, s.last().startMs)
    assertEquals(SongStructure.decode(SongStructure.encode(s)), s)
  }

  private fun voicedOut(voiceEnd: Long = 205_000) =
    Track(
      bpm = 120f,
      confidence = 0.9f,
      firstBeatOffsetMs = 250,
      durationMs = 240_000,
      downbeatOffsetMs = 250,
      headAnchorMs = 250,
      tailAnchorMs = 250,
      mixOutMs = 200_250,
      firstSoundMs = 0,
      lastSoundMs = 239_900,
      firstVocalMs = 40_000,
      lastVocalMs = voiceEnd,
    )

  private fun apartNext() =
    Track(
      bpm = 126f,
      confidence = 0.9f,
      firstBeatOffsetMs = 250,
      durationMs = 200_250,
      downbeatOffsetMs = 250,
      headAnchorMs = 250,
      tailAnchorMs = 250,
      mixInMs = 8_250,
      firstSoundMs = 0,
      lastSoundMs = 200_050,
    )

  @Test
  fun thePlannerDropsABeatMatchWhoseVocalStretchTheRendererWouldRefuse() {
    val out = voicedOut()
    val next = apartNext()
    val plan = AutomixPlanner.plan(out, next, positionMs = 100_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    // 120 vs 126 bpm is 5 % stretch, over the 3.5 % vocal cap: auto plans the plain fade instead
    // of a beat match the renderer would only refuse after spending the beat tracker on it.
    assertEquals(plan.reason, Style.SMOOTH, plan.style)
    assertTrue(plan.fade)
    assertFalse(plan.club)
    assertEquals(1f, plan.incomingSpeed, 0f)
    assertFalse(plan.vocalBlend)
    // The same placement beat sync off makes directly.
    assertEquals(
      AutomixPlanner.plan(out, next, positionMs = 100_000, fadeMs = 8_000, beatSync = false, tailRoomMs = 7_000),
      plan,
    )
  }

  @Test
  fun aClubBlendKeepsItsPlacementOverAWideVocalStretch() {
    // A voice flagged at the start (no last line measured) keeps the club blend: its own renderer
    // fallback (the long fade) is the safety net, not a placement change here.
    val out = track(sections = radioEdit, firstVocal = 20_000)
    val next = track(bpm = 126f, sections = radioEdit, firstVocal = 40_000)
    val plan = AutomixPlanner.plan(out, next, positionMs = 100_000, fadeMs = 8_000, tailRoomMs = 7_000)!!
    assertTrue("expected club blend, got ${plan.reason}", plan.club)
    assertEquals(Style.BEAT_MATCH, plan.style)
    assertTrue(plan.vocalBlend)
    assertTrue("stretch ${plan.incomingSpeed}", kotlin.math.abs(plan.incomingSpeed - 1f) > BlendRenderer.VOCAL_MAX_STRETCH)
  }

  @Test
  fun aForcedStyleIsKeptEvenOverTheVocalStretchCap() {
    val out = voicedOut(voiceEnd = 230_000)
    val next = apartNext()
    val plan =
      AutomixPlanner.plan(out, next, positionMs = 100_000, fadeMs = 8_000, tailRoomMs = 7_000, force = Style.BEAT_MATCH)!!
    assertEquals(Style.BEAT_MATCH, plan.style)
    assertTrue(plan.vocalBlend)
    assertTrue("stretch ${plan.incomingSpeed}", kotlin.math.abs(plan.incomingSpeed - 1f) > BlendRenderer.VOCAL_MAX_STRETCH)
  }

  @Test
  fun aVoiceEndingInTheTempoRideCountsAsOverTheBlend() {
    val out = track(bpm = 120f)
    val plan =
      AutomixPlanner.Plan(
        style = Style.BEAT_MATCH,
        triggerMs = 100_000,
        incomingStartMs = 2_000,
        overlapMs = 8_000,
        beatFraction = 1f / 16,
        incomingSpeed = 120f / 126f,
      )
    // The 16-beat ride at 500 ms per beat is 8 s before the trigger.
    assertEquals(8_000.0, BlendRenderer.rideMs(out.periodMs), 1e-6)
    assertTrue(AutomixPlanner.outgoingVoiceInBlend(out.copy(lastVocalMs = 92_000), plan))
    assertFalse(AutomixPlanner.outgoingVoiceInBlend(out.copy(lastVocalMs = 91_999), plan))
    // The ride is capped at the room between the lead and the join (9 s).
    assertEquals(9_000.0, BlendRenderer.rideMs(600.0), 1e-6)
    // A plan whose actual outgoing stretch is under 0.3 % does not ride, even if the incoming
    // speed itself is 0.3 % off (the reciprocal the renderer uses).
    val still = plan.copy(incomingSpeed = 1.003f)
    assertFalse(AutomixPlanner.outgoingVoiceInBlend(out.copy(lastVocalMs = 99_000), still))
  }

  @Test
  fun aManualStyleMovedEarlierIntoTheVoiceRecomputesTheFlag() {
    val out = track(durationMs = 200_250, lastVocal = 170_000)
    // The next song's entry sits late enough that the manual phrase shift back keeps its start
    // after 0 s (a shift subtracts 32 beats from both sides).
    val next = track(bpm = 120f).copy(mixInMs = 40_000)
    val auto = AutomixPlanner.plan(out, next, positionMs = 100_000, fadeMs = 8_000)!!
    assertEquals(Style.BEAT_MATCH, auto.style)
    assertFalse("auto trigger ${auto.triggerMs}, voice to 170 s", auto.vocalBlend)
    // A 64-beat manual style starts earlier than the automatic blend, into the last line.
    val styled =
      AutomixPlanner.planStyled(
        out, next, positionMs = 100_000, fadeMs = 8_000,
        flavour = AutomixPlanner.Flavour.FILTER_SWEEP, lengthBeats = 64,
      )!!
    assertTrue("styled trigger ${styled.triggerMs}", styled.triggerMs < 170_000)
    assertTrue("style flag for trigger ${styled.triggerMs}", styled.vocalBlend)
  }
}

/** A sung song is left between two of its parts (verse, chorus), never inside one. */
class PartExitTest {

  private fun rap(parts: List<SongStructure.Part>?, bpm: Float = 90f) =
    Track(
      bpm = bpm,
      confidence = 0.9f,
      firstBeatOffsetMs = 250,
      durationMs = 200_250,
      downbeatOffsetMs = 250,
      headAnchorMs = 250,
      tailAnchorMs = 250,
      firstSoundMs = 0,
      lastSoundMs = 200_050,
      firstVocalMs = 2_000,
      lastVocalMs = 195_000,
      // One loud body from the first verse to the end, as the loudness reads a rap song.
      sections = listOf(Section(0, 8_250, Kind.INTRO, 40), Section(8_250, 200_250, Kind.BODY, 90)),
      parts = parts,
    )

  private val next = Track(bpm = 92f, confidence = 0.9f, firstBeatOffsetMs = 250, durationMs = 180_000, downbeatOffsetMs = 250, headAnchorMs = 250, tailAnchorMs = 250, firstSoundMs = 0, lastSoundMs = 179_000, firstVocalMs = 9_000)

  /** Verse, chorus, verse, chorus, verse, chorus (the choruses repeat). */
  private val verses =
    listOf(
      SongStructure.Part(0, 40_250, 40),
      SongStructure.Part(40_250, 62_250, 92),
      SongStructure.Part(62_250, 102_250, 45),
      SongStructure.Part(102_250, 124_250, 90),
      SongStructure.Part(124_250, 164_250, 50),
      SongStructure.Part(164_250, 186_250, 91),
      SongStructure.Part(186_250, 200_250, 30),
    )

  /**
   * A rap song is handed over underwater in its last 30 s (YumaPlayer's window), not as its
   * second-to-last chorus ends: that left songs at 40-50 % ("cut in half"). Whatever its parts, and
   * wherever the listener is.
   */
  @Test
  fun aRapSongIsHandedOverUnderwaterInItsLast30Seconds() {
    for (parts in listOf(verses, verses.map { it.copy(repeat = 40) })) {
      for (position in listOf(60_000L, 130_000L)) {
        val out = rap(parts)
        val plan = AutomixPlanner.plan(out, next, positionMs = position, fadeMs = 8_000, tailRoomMs = 7_000)!!
        assertTrue(plan.reason, plan.underwater)
        val end = out.audibleEndMs
        val blendEnd = plan.triggerMs + plan.overlapMs
        assertTrue("starts at ${plan.triggerMs}, the music ends at $end", plan.triggerMs >= end - 30_000 - 1)
        assertTrue("ends at $blendEnd, past $end", blendEnd <= end)
        assertTrue("leaves ${end - blendEnd} ms unplayed", end - blendEnd <= 12_000)
      }
    }
  }

  @Test
  fun thePartsSurviveTheStoredSections() {
    val secs = listOf(Section(0, 8_250, Kind.INTRO, 40), Section(8_250, 200_250, Kind.BODY, 90))
    val s = SongStructure.encode(secs, verses)
    assertEquals(secs, SongStructure.decode(s))
    assertEquals(verses, SongStructure.decodeParts(s))
    assertEquals(null, SongStructure.decodeParts(SongStructure.encode(secs)))
  }

  @Test
  fun theSoundOfASongGivesItsParts() {
    // Two sounds taking turns every 24 s: A (a 220 Hz tone) and B (a 330 Hz + 3 kHz chord).
    val rate = 16_000
    val f = SongStructure.Features(rate)
    val n = rate * 192
    val x = FloatArray(n) { i ->
      val t = i.toDouble() / rate
      val b = ((t / 24).toInt() % 2) == 1
      (if (b) 0.3 * sin(2 * Math.PI * 330 * t) + 0.2 * sin(2 * Math.PI * 3_000 * t) else 0.5 * sin(2 * Math.PI * 220 * t)).toFloat()
    }
    f.add(x)
    val parts = SongStructure.parts(f, 120f, 0.0, 192_000)
    assertNotNull(parts)
    // Boundaries every 24 s (on the bar), within a bar.
    val inner = parts!!.dropLast(1).map { it.endMs }
    assertTrue("boundaries $inner", inner.isNotEmpty() && inner.all { b -> (1..7).any { k -> kotlin.math.abs(b - k * 24_000L) <= 2_000 } })
    // Each sound comes back: every whole part repeats.
    assertTrue("repeats ${parts.map { it.repeat }}", parts.drop(1).dropLast(1).all { it.repeat >= SongStructure.CHORUS_REPEAT })
  }
}
