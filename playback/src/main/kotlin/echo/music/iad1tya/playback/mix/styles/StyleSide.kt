/*
 * YumaPlayer (2026) | Modified work by MuwMix
 * Mochy-Music (2026) | Original work by © Mochy
 * GPL-3.0 License | Contributors: see git history
 *
 * Ported to Echo Music: the per-side DSP of YumaPlayer's CrossmixTransitionAudioProcessor (its
 * Dsp, Svf and Reverb), for a blend rendered ahead: the side's samples come in already placed and
 * in time, so the beat lock, the clock calibration and the finishing glide are left out, and the
 * two sides' joint level is passed in rather than shared between two players.
 */

package echo.music.iad1tya.playback.mix.styles

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * One song's side of a crossmix style: the [FxParams] a style gives at each beat, played on that
 * song's stereo samples (filters, three-band isolator, steep bass cut, echo, reverb, gate, flanger,
 * crush, width, pan and orbit, noise, and the deck: loop roll, spin-back, tape stop).
 */
class StyleSide(private val rate: Int) {
  private val historyL: FloatArray
  private val historyR: FloatArray
  private val historyMask: Int
  private var writeHead = 0L

  private val echoL = FloatArray((rate * MAX_ECHO_SECONDS).toInt())
  private val echoR = FloatArray(echoL.size)
  private var echoCursor = 0
  private var echoToneL = 0f
  private var echoToneR = 0f
  private var echoLowL = 0f
  private var echoLowR = 0f

  private val reverb = Reverb(rate)
  private val highPassL = Svf()
  private val highPassR = Svf()
  private val lowPassL = Svf()
  private val lowPassR = Svf()
  private val bandLowL = Svf()
  private val bandLowR = Svf()
  private val bandHighL = Svf()
  private val bandHighR = Svf()
  // two stages make the bass cut a steep 24 db per octave, so the kick the swap hands away is really gone
  private val bassCutL1 = Svf()
  private val bassCutL2 = Svf()
  private val bassCutR1 = Svf()
  private val bassCutR2 = Svf()
  private var bassCutOn = false
  private var bassCutMix = 0f
  private val noiseFilter = Svf()

  private val flangerL = FloatArray((rate * 0.02f).toInt() + 4)
  private val flangerR = FloatArray(flangerL.size)
  private var flangerCursor = 0
  private var flangerPhase = 0.0

  private var crushHoldL = 0f
  private var crushHoldR = 0f
  private var crushCounter = 0f
  private var noiseSeed = 0x2545F491
  private var gateLevel = 1f

  private var deckMode = FxParams.Deck.Live
  private var readHead = 0.0
  private var deckSpeed = 1.0
  private var loopStart = 0.0
  private var loopFrames = 0.0
  private var loopMarkBeat = Float.NaN
  private var deckFade = 1f

  /** This side's recent peak: the blend is over once the outgoing side's is gone. */
  var peak = 0f
    private set

  private var gain = 0f
  private var lowBand = 1f
  private var midBand = 1f
  private var highBand = 1f
  private var echoSend = 0f
  private var reverbSend = 0f
  private var flangerMix = 0f
  private var crush = 0f
  private var panAngle = 0f
  private var width = 1f
  private var noiseLevel = 0f
  private var started = false

  init {
    val frames = Integer.highestOneBit(rate * HISTORY_SECONDS) * 2
    historyL = FloatArray(frames)
    historyR = FloatArray(frames)
    historyMask = frames - 1
  }

  /** Whether an echo or the room still rings: the side is not done until they are out. */
  val ringing: Boolean
    get() = reverb.ringing || abs(echoToneL) > 1e-6f || abs(echoToneR) > 1e-6f

  /**
   * [frames] interleaved stereo frames of [input] from [inOffset] (samples), played with [params]
   * at transition [beat], added into [output] from [outOffset]. [beatFrames] is the song's own beat
   * (echo times, gates).
   */
  fun process(
    input: FloatArray,
    inOffset: Int,
    output: FloatArray,
    outOffset: Int,
    frames: Int,
    params: FxParams,
    beat: Float,
    beatFrames: Double,
  ) {
    if (!started) {
      // first block: start the glides where the style is, so nothing sweeps in from defaults
      gain = params.gain; echoSend = params.echoSend; reverbSend = params.reverbSend
      lowBand = params.lowBand; midBand = params.midBand; highBand = params.highBand
      flangerMix = params.flangerMix; crush = params.crush; width = params.width
      noiseLevel = params.noiseLevel
      started = true
    }
    val sr = rate.toFloat()
    val inv = 1f / frames

    val gainT = params.gain
    val lowT = params.lowBand
    val midT = params.midBand
    val highT = params.highBand
    val echoT = params.echoSend
    val reverbT = params.reverbSend
    val flangerT = params.flangerMix
    val crushT = params.crush
    val widthT = params.width
    val noiseT = params.noiseLevel
    val orbitAngle = if (params.orbit > 0f) (params.orbit * sin(2.0 * PI * beat / params.orbitBeats)).toFloat() else 0f
    val panT = (params.pan + orbitAngle).coerceIn(-1f, 1f)

    // a sweep resting at its 20 Hz end is "off": nothing is engaged until it really moves
    val hpOn = params.lowCutHz > 21f
    val lpOn = params.highCutHz < 19_000f
    if (hpOn) { highPassL.set(params.lowCutHz, params.resonance, sr); highPassR.copyCoefficients(highPassL) }
    if (lpOn) { lowPassL.set(params.highCutHz, params.resonance, sr); lowPassR.copyCoefficients(lowPassL) }
    val isolate = lowT != 1f || midT != 1f || highT != 1f || lowBand != 1f || midBand != 1f || highBand != 1f
    if (isolate) {
      bandLowL.set(220f, 0.6f, sr); bandLowR.copyCoefficients(bandLowL)
      bandHighL.set(2_600f, 0.6f, sr); bandHighR.copyCoefficients(bandHighL)
    }
    // the bass cut fades into the path when it's wanted and back out once it's done, never switched in one step
    val bassCutWanted = params.bassCut > 0.001f
    if (bassCutWanted) bassCutOn = true
    val bassCutStep = 1f / (0.03f * sr)
    if (bassCutOn) {
      val hz = BASS_CUT_FROM_HZ * (BASS_CUT_TO_HZ / BASS_CUT_FROM_HZ).pow(params.bassCut.coerceIn(0f, 1f))
      bassCutL1.set(hz, BUTTERWORTH_Q1, sr); bassCutR1.copyCoefficients(bassCutL1)
      bassCutL2.set(hz, BUTTERWORTH_Q2, sr); bassCutR2.copyCoefficients(bassCutL2)
    }
    val noiseOn = noiseT > 0f || noiseLevel > 0.0001f
    if (noiseOn) noiseFilter.set(params.noiseHz, 1.6f, sr)

    val echoFrames = (params.echoBeats * beatFrames).coerceIn(32.0, echoL.size - 2.0).toInt()
    val feedback = params.echoFeedback.coerceIn(0f, 0.92f)
    // fed so the repeats settle at the song's own level whatever the feedback
    val echoInput = sqrt(1f - feedback * feedback)
    val attack = 1f - exp(-1f / (0.001f * sr))
    val release = 1f - exp(-1f / (0.15f * sr))
    val toneCoefficient = 0.08f + 0.85f * params.echoTone
    reverb.configure(params.reverbSize, params.reverbFreeze)

    // gate: on for the first part of each step, with 2 ms edges
    val gateOn = params.gateDepth > 0.001f
    val gateEdge = 1f / (0.002f * sr)
    val stepsPerFrame = params.gateDivision / beatFrames.toFloat()
    var gatePhase = if (gateOn) frac(beat * params.gateDivision) else 0f

    updateDeck(params, beat, beatFrames)

    val crushStep = 1f + crushT * 15f
    val crushLevels = 65_536f / (1 shl (crushT * 11f).toInt().coerceIn(0, 11))

    for (i in 0 until frames) {
      var l = input[inOffset + i * 2]
      var r = input[inOffset + i * 2 + 1]
      val dryL = l
      val dryR = r

      // record what just arrived, then read the deck
      val w = (writeHead and historyMask.toLong()).toInt()
      historyL[w] = l
      historyR[w] = r
      writeHead++

      when (deckMode) {
        FxParams.Deck.Live -> Unit
        FxParams.Deck.Loop -> {
          val offset = ((readHead - loopStart) % loopFrames).let { if (it < 0) it + loopFrames else it }
          val pos = loopStart + offset
          l = readHistory(historyL, pos)
          r = readHistory(historyR, pos)
          // a 3 ms crossfade over the loop seam
          val seam = 0.003 * rate
          if (offset > loopFrames - seam) {
            val t = ((offset - (loopFrames - seam)) / seam).toFloat()
            val head = loopStart + (offset - (loopFrames - seam))
            l = l * (1f - t) + readHistory(historyL, head) * t
            r = r * (1f - t) + readHistory(historyR, head) * t
          }
          readHead += 1.0
        }
        FxParams.Deck.SpinBack, FxParams.Deck.TapeStop -> {
          l = readHistory(historyL, readHead)
          r = readHistory(historyR, readHead)
          readHead += deckSpeed
          // never read past what has been recorded, nor further back than kept
          readHead = readHead.coerceIn((writeHead - historyL.size + 8).toDouble(), (writeHead - 1).toDouble())
        }
      }
      if (deckFade < 1f) {
        // switching decks crossfades from the live signal over ~4 ms
        l = dryL + (l - dryL) * deckFade
        r = dryR + (r - dryR) * deckFade
        deckFade = min(1f, deckFade + 1f / (0.004f * sr))
      }

      gain += (gainT - gain) * inv * 4f
      lowBand += (lowT - lowBand) * inv * 4f
      midBand += (midT - midBand) * inv * 4f
      highBand += (highT - highBand) * inv * 4f
      echoSend += (echoT - echoSend) * inv * 4f
      reverbSend += (reverbT - reverbSend) * inv * 4f
      flangerMix += (flangerT - flangerMix) * inv * 4f
      crush += (crushT - crush) * inv * 4f
      width += (widthT - width) * inv * 4f
      noiseLevel += (noiseT - noiseLevel) * inv * 4f
      panAngle += (panT - panAngle) * inv * 4f

      // three-band isolator: low, high, and what's between
      if (isolate) {
        val lowL = bandLowL.lowPass(l)
        val lowR = bandLowR.lowPass(r)
        val highL = bandHighL.highPass(l)
        val highR = bandHighR.highPass(r)
        l = lowL * lowBand + (l - lowL - highL) * midBand + highL * highBand
        r = lowR * lowBand + (r - lowR - highR) * midBand + highR * highBand
      }
      if (hpOn) { l = highPassL.highPass(l); r = highPassR.highPass(r) }
      if (lpOn) { l = lowPassL.lowPass(l); r = lowPassR.lowPass(r) }
      if (bassCutOn) {
        bassCutMix = if (bassCutWanted) min(1f, bassCutMix + bassCutStep) else max(0f, bassCutMix - bassCutStep)
        val cutL = bassCutL2.highPass(bassCutL1.highPass(l))
        val cutR = bassCutR2.highPass(bassCutR1.highPass(r))
        l += (cutL - l) * bassCutMix
        r += (cutR - r) * bassCutMix
      }

      if (flangerMix > 0.001f) {
        flangerPhase += params.flangerRateHz / sr
        if (flangerPhase >= 1.0) flangerPhase -= 1.0
        val delay = (0.0006 + 0.0042 * (0.5 + 0.5 * sin(2 * PI * flangerPhase))) * rate
        val readPos = flangerCursor - delay
        val fl = readRing(flangerL, readPos)
        val fr = readRing(flangerR, readPos + 0.0007 * rate)
        flangerL[flangerCursor] = l + fl * 0.55f
        flangerR[flangerCursor] = r + fr * 0.55f
        flangerCursor = (flangerCursor + 1) % flangerL.size
        l += (fl - l) * flangerMix * 0.5f
        r += (fr - r) * flangerMix * 0.5f
      }

      if (crush > 0.001f) {
        crushCounter += 1f
        if (crushCounter >= crushStep) {
          crushCounter -= crushStep
          crushHoldL = (l * crushLevels).roundToInt() / crushLevels
          crushHoldR = (r * crushLevels).roundToInt() / crushLevels
        }
        l += (crushHoldL - l) * crush
        r += (crushHoldR - r) * crush
      }

      // the gate chops the track itself, never its echoes
      var gate = 1f
      if (gateOn) {
        gatePhase += stepsPerFrame
        if (gatePhase >= 1f) gatePhase -= floor(gatePhase)
        val open = gatePhase < params.gateDuty
        val target = if (open) 1f else 1f - params.gateDepth
        gateLevel += (target - gateLevel).coerceIn(-gateEdge, gateEdge)
        gate = gateLevel
      }

      val sendL = l
      val sendR = r
      var mixL = l * gain * gate
      var mixR = r * gain * gate

      // beat-synced echo: dark or bright repeats, optionally bouncing side to side
      if (echoSend > 0.0005f || abs(echoToneL) > 1e-6f) {
        val read = (echoCursor - echoFrames + echoL.size) % echoL.size
        val el = echoL[read]
        val er = echoR[read]
        echoToneL += toneCoefficient * (el - echoToneL)
        echoToneR += toneCoefficient * (er - echoToneR)
        echoLowL += 0.004f * (echoToneL - echoLowL)
        echoLowR += 0.004f * (echoToneR - echoLowR)
        val wetL = echoToneL - echoLowL
        val wetR = echoToneR - echoLowR
        if (params.echoPingPong) {
          echoL[echoCursor] = sendR * echoSend * echoInput + wetR * feedback + DENORMAL
          echoR[echoCursor] = sendL * echoSend * echoInput + wetL * feedback + DENORMAL
        } else {
          echoL[echoCursor] = sendL * echoSend * echoInput + wetL * feedback + DENORMAL
          echoR[echoCursor] = sendR * echoSend * echoInput + wetR * feedback + DENORMAL
        }
        echoCursor = (echoCursor + 1) % echoL.size
        mixL += wetL
        mixR += wetR
      }

      if (reverbSend > 0.0005f || reverb.ringing) {
        reverb.process(sendL * reverbSend, sendR * reverbSend)
        mixL += reverb.outL
        mixR += reverb.outR
      }

      if (noiseLevel > 0.0001f) {
        noiseSeed = noiseSeed * 1_664_525 + 1_013_904_223
        val white = (noiseSeed ushr 9) * (1f / 4_194_304f) - 1f
        val band = noiseFilter.bandPass(white) * noiseLevel
        mixL += band
        mixR += band
      }

      // width, then an equal-power pan
      if (width != 1f) {
        val mid = (mixL + mixR) * 0.5f
        val side = (mixL - mixR) * 0.5f * width
        mixL = mid + side
        mixR = mid - side
      }
      if (abs(panAngle) > 0.001f) {
        val angle = (panAngle + 1f) * (PI.toFloat() / 4f)
        mixL *= cos(angle) * SQRT2
        mixR *= sin(angle) * SQRT2
      }

      // No level of its own here: the renderer limits the two songs summed (Yuma's joint limiter
      // turned a lone song down too, and the player then took over a step louder).
      val level = max(abs(mixL), abs(mixR))
      if (!level.isNaN()) peak += (level - peak) * (if (level > peak) attack else release)

      if (mixL.isNaN() || mixR.isNaN()) { mixL = 0f; mixR = 0f }
      output[outOffset + i * 2] += mixL
      output[outOffset + i * 2 + 1] += mixR
    }
    // faded all the way out: off, and fresh for the next time it's wanted
    if (bassCutOn && !bassCutWanted && bassCutMix <= 0f) {
      bassCutOn = false
      for (f in arrayOf(bassCutL1, bassCutL2, bassCutR1, bassCutR2)) f.clear()
    }
  }

  /** The song's [frames] frames before the blend, into the deck's memory: a loop or a spin-back reaches back into them. */
  fun prime(input: FloatArray, inOffset: Int, frames: Int) {
    for (i in 0 until frames) {
      val w = (writeHead and historyMask.toLong()).toInt()
      historyL[w] = input[inOffset + i * 2]
      historyR[w] = input[inOffset + i * 2 + 1]
      writeHead++
    }
  }

  /** decks change on beat boundaries; the read head starts where the music is */
  private fun updateDeck(p: FxParams, beat: Float, beatFrames: Double) {
    val live = (writeHead - 1).toDouble()
    when (p.deck) {
      FxParams.Deck.Live -> if (deckMode != FxParams.Deck.Live) { deckMode = FxParams.Deck.Live; deckFade = 0f; loopMarkBeat = Float.NaN }
      FxParams.Deck.Loop -> {
        val length = (p.deckAmount * beatFrames).coerceIn(64.0, historyL.size / 2.0)
        if (deckMode != FxParams.Deck.Loop || p.deckMark != loopMarkBeat) {
          // a new loop: from the start of the beat it's marked on, in what's been recorded
          val beatsBack = (beat - p.deckMark).coerceAtLeast(0f)
          loopStart = live - beatsBack * beatFrames
          readHead = live
          loopFrames = length
          if (deckMode != FxParams.Deck.Loop) deckFade = 0f
          deckMode = FxParams.Deck.Loop
          loopMarkBeat = p.deckMark
        }
      }
      FxParams.Deck.SpinBack -> {
        if (deckMode != FxParams.Deck.SpinBack) { readHead = live; deckMode = FxParams.Deck.SpinBack; deckFade = 0f }
        // a hand pulling the record back hard, then letting it coast to a stop
        val t = p.deckAmount
        deckSpeed = -(3.2 * (1.0 - t) * (1.0 - t) + 0.02)
      }
      FxParams.Deck.TapeStop -> {
        if (deckMode != FxParams.Deck.TapeStop) { readHead = live; deckMode = FxParams.Deck.TapeStop; deckFade = 0f }
        val t = p.deckAmount.toDouble()
        deckSpeed = max(0.0, 1.0 - t * sqrt(t))
      }
    }
  }

  private fun readHistory(buffer: FloatArray, position: Double): Float {
    // four-point Hermite: clean even when the read speed swings through zero
    val base = floor(position)
    val f = (position - base).toFloat()
    val i = base.toLong()
    val ym1 = buffer[((i - 1) and historyMask.toLong()).toInt()]
    val y0 = buffer[(i and historyMask.toLong()).toInt()]
    val y1 = buffer[((i + 1) and historyMask.toLong()).toInt()]
    val y2 = buffer[((i + 2) and historyMask.toLong()).toInt()]
    val c1 = 0.5f * (y1 - ym1)
    val c2 = ym1 - 2.5f * y0 + 2f * y1 - 0.5f * y2
    val c3 = 0.5f * (y2 - ym1) + 1.5f * (y0 - y1)
    return ((c3 * f + c2) * f + c1) * f + y0
  }

  private fun readRing(buffer: FloatArray, position: Double): Float {
    var p = position
    while (p < 0) p += buffer.size
    val i = p.toInt() % buffer.size
    val f = (p - floor(p)).toFloat()
    return buffer[i] + (buffer[(i + 1) % buffer.size] - buffer[i]) * f
  }

  private fun frac(x: Float): Float = x - floor(x)

  /** a topology-preserving state-variable filter: stays stable while its cutoff sweeps */
  private class Svf {
    private var g = 0f
    private var k = 1.414f
    private var a1 = 0f
    private var a2 = 0f
    private var a3 = 0f
    private var ic1 = 0f
    private var ic2 = 0f
    private var low = 0f
    private var band = 0f
    private var high = 0f

    fun set(cutoffHz: Float, q: Float, sampleRate: Float) {
      val fc = cutoffHz.coerceIn(10f, sampleRate * 0.45f)
      g = tan(PI.toFloat() * fc / sampleRate)
      k = 1f / q.coerceIn(0.3f, 8f)
      a1 = 1f / (1f + g * (g + k))
      a2 = g * a1
      a3 = g * a2
    }

    fun copyCoefficients(other: Svf) { g = other.g; k = other.k; a1 = other.a1; a2 = other.a2; a3 = other.a3 }

    private fun tick(x: Float) {
      val v3 = x - ic2
      val v1 = a1 * ic1 + a2 * v3
      val v2 = ic2 + a2 * ic1 + a3 * v3
      ic1 = 2f * v1 - ic1 + DENORMAL
      ic2 = 2f * v2 - ic2 + DENORMAL
      low = v2
      band = v1
      high = x - k * v1 - v2
    }

    fun lowPass(x: Float): Float { tick(x); return low }
    fun highPass(x: Float): Float { tick(x); return high }
    fun bandPass(x: Float): Float { tick(x); return band * k }
    fun clear() { ic1 = 0f; ic2 = 0f; low = 0f; band = 0f; high = 0f }
  }

  /** Freeverb, scaled to the sample rate: eight combs and four allpasses a side */
  private class Reverb(sampleRate: Int) {
    private val combTuning = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
    private val allpassTuning = intArrayOf(556, 441, 341, 225)
    private val spread = 23
    private val scale = sampleRate / 44_100f
    private val combsL = Array(8) { FloatArray((combTuning[it] * scale).toInt()) }
    private val combsR = Array(8) { FloatArray(((combTuning[it] + spread) * scale).toInt()) }
    private val combIndex = IntArray(8)
    private val combIndexR = IntArray(8)
    private val filterStoreL = FloatArray(8)
    private val filterStoreR = FloatArray(8)
    private val allL = Array(4) { FloatArray((allpassTuning[it] * scale).toInt()) }
    private val allR = Array(4) { FloatArray(((allpassTuning[it] + spread) * scale).toInt()) }
    private val allIndex = IntArray(4)
    private val allIndexR = IntArray(4)
    private var feedback = 0.84f
    private var damp = 0.25f
    var outL = 0f
      private set
    var outR = 0f
      private set
    private var energy = 0f
    val ringing: Boolean
      get() = energy > 1e-6f

    fun configure(size: Float, freeze: Float) {
      feedback = (0.7f + 0.28f * size.coerceIn(0f, 1f)) * (1f - freeze) + 0.995f * freeze
      damp = 0.3f * (1f - freeze)
    }

    fun process(inL: Float, inR: Float) {
      val input = (inL + inR) * 0.015f
      var l = 0f
      var r = 0f
      for (c in 0 until 8) {
        l += comb(combsL[c], combIndex, c, filterStoreL, input)
        r += comb(combsR[c], combIndexR, c, filterStoreR, input)
      }
      for (a in 0 until 4) {
        l = allpass(allL[a], allIndex, a, l)
        r = allpass(allR[a], allIndexR, a, r)
      }
      outL = l * 2.6f
      outR = r * 2.6f
      energy = energy * 0.999f + (abs(outL) + abs(outR)) * 0.001f
    }

    private fun comb(buffer: FloatArray, index: IntArray, n: Int, store: FloatArray, input: Float): Float {
      val i = index[n]
      val output = buffer[i]
      store[n] = output * (1f - damp) + store[n] * damp + DENORMAL
      buffer[i] = input + store[n] * feedback
      index[n] = if (i + 1 >= buffer.size) 0 else i + 1
      return output
    }

    private fun allpass(buffer: FloatArray, index: IntArray, n: Int, input: Float): Float {
      val i = index[n]
      val buffered = buffer[i]
      val output = -input + buffered
      buffer[i] = input + buffered * 0.5f + DENORMAL
      index[n] = if (i + 1 >= buffer.size) 0 else i + 1
      return output
    }
  }

  companion object {
    /** Frames per [process] call: the style is evaluated this often (Yuma's block). */
    const val BLOCK = 32
    private const val HISTORY_SECONDS = 8
    private const val MAX_ECHO_SECONDS = 2.5f
    // the bass cut rides from out of the way (20 hz) to where the kick and bass line end (200 hz)
    private const val BASS_CUT_FROM_HZ = 20f
    private const val BASS_CUT_TO_HZ = 200f
    // the two quality factors of a fourth-order butterworth
    private const val BUTTERWORTH_Q1 = 0.5412f
    private const val BUTTERWORTH_Q2 = 1.3066f
    private const val DENORMAL = 1e-20f
    private val SQRT2 = sqrt(2f)
  }
}
