package echo.music.iad1tya.playback.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToLong
import timber.log.Timber

/**
 * Offline beat analysis for automix. Classical DSP, no ML (see [BeatDsp]): the tempo comes from 18 s
 * in the middle of the song; the beats and bars near the start and the end, where the mixes happen,
 * are measured there again instead of being extrapolated from the middle, so the grid holds to the
 * millisecond where it is used.
 */
object BeatAnalyzer {

  /**
   * Bumped when the analysis changes so stored rows are redone once. 9: a grid measured on a
   * downloaded file (8) sits on another master than the YouTube encode the mix plays, so those
   * rows are measured again on the stream the mix uses. 10: the confidence leaves out a window
   * with no beat to speak of (a techno breakdown in the middle of the song pulled solid grids under
   * the blend threshold). 11: the sections carry the song's parts (verses, choruses) from its
   * sound, which a rap song needs to be left between two of them. 12: the sections are labelled
   * the way ClubCraft labels them (a drop needs the drums, the bass and 85 % of the loudest part;
   * build-ups before drops; the outro is what follows the last drop with less in it). 13: the voice
   * is looked for over the first 60 s and the last 90 s, where blends now start and end. 15: where
   * the voice is over those last 90 s is kept (not only where it ends): a sung song is left in a
   * pause between two verses, never inside one ("Biblioteca" was left on a change of part in the
   * middle of its last verse). 14 was the tracked grid of 13. 17: a short line just before the
   * first one counts as its start ("WAP WAP" was blended in with its first words under the outgoing
   * voice). 16 was the tracked grid of 15. 21: a tempo the beats did not hold is searched for (18 was
   * the tracked grid of 17). 25: on the song's own clock, whatever file it was read from
   * ([AacClock]); the tracked grids of 18 and 22 are put on it where the file is known ([onSongClock]).
   */
  const val VERSION = 25

  /**
   * The version of a grid found by Beat This! — the analysis the PC bench mixes on. A grid from the
   * onset statistics (the model off) keeps [VERSION], so when the model comes back those songs are
   * measured once more with it instead of the mix working on a lesser grid.
   */
  const val TRACKED_VERSION = VERSION + 2

  /**
   * A tracked grid from before the tempo was read from the whole song ([SongPulse]): a finished
   * analysis, but for its tempo, which is read from the song once it comes near ([retimed]).
   */
  const val KEPT_VERSION = VERSION + 1

  /** Whether a stored analysis still counts, [expected] being the version asked for now. */
  fun isCurrent(version: Int, expected: Int): Boolean = version >= expected || version == KEPT_VERSION

  /** The tracked analyses from before [AacClock]: the same measure, some of them on a late clock. */
  private const val CLOCKLESS_TRACKED_VERSION = 22
  private const val CLOCKLESS_KEPT_VERSION = 18

  /**
   * How many ms earlier a stored analysis of [version] is to be put to stand on the song's clock,
   * or null when it cannot be told (it is made again) or does not need it.
   */
  fun onSongClock(version: Int, confidence: Float, durationMs: Long, local: Boolean): Long? {
    if (version != CLOCKLESS_TRACKED_VERSION && !(version == CLOCKLESS_KEPT_VERSION && confidence >= SHAKY_GRID)) return null
    if (local) return 0L
    return when (AacClock.storedFrom(durationMs)) {
      AacClock.StoredFrom.OPUS -> 0L
      AacClock.StoredFrom.LATE_AAC -> AacClock.HE_LATE_MS.toLong()
      AacClock.StoredFrom.UNKNOWN -> null
    }
  }

  /** A whole song gone through once, without the beat tracker: seconds instead of a minute. */
  class Listened(val pulse: SongPulse, val features: SongStructure.Features, val durationMs: Long, /** To its end. */ val complete: Boolean, val note: String = "")

  /** What changes of a stored analysis when its tempo does. */
  class Retimed(val bpm: Float, val firstBeatOffsetMs: Long, val downbeatOffsetMs: Long?, val headAnchorMs: Long?, val tailAnchorMs: Long?, val sections: String?)

  /**
   * A stored analysis on the tempo of the whole song: its beats stay where the tracker heard them, at
   * the start, in the middle and at the end, and are counted at that tempo between them; its sections
   * are measured on those bars (0.5 % off, they were two beats out at the end of a song). Null when
   * it has that tempo already, or the song keeps none.
   */
  fun retimed(bpm: Float, firstBeatMs: Long, downbeatMs: Long?, headAnchorMs: Long?, tailAnchorMs: Long?, sections: String?, song: Listened): Retimed? {
    val was = 60_000.0 / bpm
    val now = song.pulse.periodMs(was)?.takeIf { abs(it / was - 1) > SAME_TEMPO } ?: return null
    // Both were heard in the middle window, and counted back to the start of the song from there.
    val heardFrom = max(0.0, song.durationMs / 2.0 - WINDOW_US / 2_000)
    fun heard(at: Long, beats: Int) = snapUp(heardFrom, at.toDouble(), was * beats)
    val at = listOfNotNull(headAnchorMs?.toDouble(), heard(firstBeatMs, 1), tailAnchorMs?.toDouble())
    // Beats fitted at a tempo that is not the song's are up to 60 ms off it, each window its own way:
    // which beat they are still holds, where it falls is told by the attacks.
    val line = if (abs(now / was - 1) > MISREAD_TEMPO) song.pulse.beatNear(now, at) else null
    fun placed(x: Double) = if (line == null) x else snapNearest(x, line, now)
    val newBpm = (60_000 / now).toFloat()
    val beat = positiveMod(placed(heard(firstBeatMs, 1)), now).roundToLong()
    val bar = downbeatMs?.let { positiveMod(placed(heard(it, 4)), now * 4).roundToLong() }
    val head = headAnchorMs?.let { placed(it.toDouble()).let { x -> if (x < 0) x + 4 * now else x }.roundToLong() }
    val tail = tailAnchorMs?.let { placed(it.toDouble()).roundToLong() }
    val measured = sectionsOf(song.features, newBpm, (head ?: bar ?: beat).toDouble(), song.durationMs)
    return Retimed(newBpm, beat, bar, head, tail, SongStructure.withVoices(measured, SongStructure.decodeVoices(sections)))
  }

  /** Under this, two tempos are one: 20 ms over a song. */
  private const val SAME_TEMPO = 0.0001

  /** Over this, the beats of a window drift from the grid they were fitted to (27 ms over its 18 s). */
  private const val MISREAD_TEMPO = 0.0015

  /** The song's sections, parts and first drums as they are stored; null when none could be measured. */
  private fun sectionsOf(f: SongStructure.Features, bpm: Float, anchorMs: Double, durationMs: Long, shouldCancel: () -> Boolean = { false }): String? =
    runCatching {
        val secs = SongStructure.analyze(f, bpm, anchorMs, durationMs)
        if (shouldCancel()) return@runCatching null
        val parts = runCatching { SongStructure.parts(f, bpm, anchorMs, durationMs) }.getOrNull()
        if (shouldCancel()) return@runCatching null
        val drumsIn = runCatching { SongStructure.drumsInMs(f, bpm, anchorMs) }.getOrNull()
        if (secs == null && parts == null) null else SongStructure.encode(secs.orEmpty(), parts, drumsIn)
      }
      .onFailure { Timber.tag(TAG).d("Sections not measured (%s)", it.message) }
      .getOrNull()
  data class Result(
    val bpm: Float,
    /** A beat of the grid measured in the middle: beats are at this + k * 60000 / bpm. */
    val firstBeatOffsetMs: Long,
    val confidence: Float,
    /** Where the intro ends (energy reaches the song's body), on a downbeat. Null: starts hot. */
    val mixInPointMs: Long? = null,
    /** Where the outro starts (energy leaves the body), on a downbeat. Null: loud to the end. */
    val mixOutPointMs: Long? = null,
    /** 0=C, 1=C#, ... 11=B. Null when the chroma signal was too weak to call a key. */
    val keyPitchClass: Int? = null,
    val keyIsMinor: Boolean? = null,
    /** A first beat of a bar of the middle grid. */
    val downbeatOffsetMs: Long? = null,
    /** A first beat of a bar measured in the first seconds of the song. */
    val headAnchorMs: Long? = null,
    /** A first beat of a bar measured in the last seconds of the song. */
    val tailAnchorMs: Long? = null,
    /** Where the audio starts after leading silence. */
    val firstSoundMs: Long? = null,
    /** Where the audio ends before trailing silence. */
    val lastSoundMs: Long? = null,
    /** Length of the analyzed audio, to tell another edit of the song apart. */
    val durationMs: Long = 0L,
    /** How the beat phase was chosen, for the log. */
    val phaseNote: String = "",
    /** Where the first voice starts (singing, rap), when the start was analysed for it. */
    val firstVocalMs: Long? = null,
    /** Where the last voice ends, when the end was analysed for it. */
    val lastVocalMs: Long? = null,
    /** The whole song's sections, encoded ([SongStructure.encode]), when all of it was read; the
     *  voice over its end after them ([SongStructure.withVoices]). */
    val sections: String? = null,
    /** Where the voice is over the song's end (song ms), and from where it was looked for. */
    val tailVoices: SongStructure.Voices? = null,
    /** Whether Beat This! found this grid (else onset statistics did): the two are not the same
     *  analysis, and the mix wants the model's when the model is there. */
    val tracked: Boolean = false,
  )

  /** Decoded parts of a song, positions in ms from its start. */
  class Windows(
    val durationMs: Long,
    val middle: MonoPcm? = null,
    val middleStartMs: Long = 0L,
    val head: MonoPcm? = null,
    val headStartMs: Long = 0L,
    val tail: MonoPcm? = null,
    val tailStartMs: Long = 0L,
    /**
     * Longer windows the voice is looked for in (the first [VOICE_HEAD_MS], the last
     * [VOICE_TAIL_MS]): the blends now start up to 160 beats before the end and the next song up
     * to 40 % in, past what the 20 s and 30 s windows heard. [head] and [tail] when not given.
     */
    val voiceHead: MonoPcm? = null,
    val voiceTail: MonoPcm? = null,
    val voiceTailStartMs: Long = 0L,
    /** What went wrong reading the windows, for the log. */
    val note: String = "",
    /** The whole song's attacks, when it was decoded whole. */
    val pulse: SongPulse? = null,
  )

  private const val TAG = "BeatAnalyzer"

  /** Analysis window: 18s taken from the middle of the track. */
  private const val WINDOW_US = 18_000_000L

  /** Windows where the mixes happen. */
  private const val HEAD_WINDOW_US = 20_000_000L
  private const val TAIL_WINDOW_US = 30_000_000L

  /** How far from the start and the end a voice is looked for (see [Windows.voiceHead]). */
  const val VOICE_HEAD_MS = 60_000L
  const val VOICE_TAIL_MS = 90_000L

  /** Canonical BPM range; octave-fold estimates into it (61.9 -> 123.8, 160 -> 80...). */
  private const val MIN_CANONICAL_BPM = 70f
  private const val MAX_CANONICAL_BPM = 140f
  private const val ENERGY_BLOCK_MS = 500
  private const val SOUND_BLOCK_MS = 10
  private const val MAX_INTRO_SKIP_MS = 20_000L
  private const val MAX_OUTRO_CUT_MS = 45_000L

  /** Comb strength from which a window has a beat of its own (1 = none). */
  private const val MIN_LOCAL_BEAT_STRENGTH = 1.3f

  /** Fewest beats the tracker must find in a window for it to count. */
  private const val MIN_TRACKED_BEATS = 8
  /** A tracked beat this close to the fitted grid counts as on it. */
  private const val ON_GRID_MS = 35.0

  /** Under this share of the beats on it, a grid is not believed. */
  const val SHAKY_GRID = 0.5

  /** From this share of its beats on the grid, a window says where the song's beats and bars are. */
  private const val LEADING_GRID = 0.75

  /**
   * The beat period (60 to 200 bpm, in steps of 0.4 %) with the best [score]; twice as long when that
   * scores nearly as well (a window counted at double speed does not double the song's tempo).
   */
  private fun searchPeriod(score: (Double) -> Double): Double? {
    val tried = generateSequence(300.0) { it * 1.004 }.takeWhile { it < 1_000.0 }.map { it to score(it) }.toList()
    val best = tried.maxByOrNull { it.second }?.takeIf { it.second > 0 } ?: return null
    return tried.filter { abs(it.first / best.first / 2 - 1) < 0.01 && it.second >= 0.9 * best.second }
      .maxByOrNull { it.second }?.first ?: best.first
  }

  /** Beat vs offbeat margin below which the beat is not trusted for a beat-matched mix. */
  private const val MIN_HALF_BEAT_MARGIN = 0.04

  /** Bar-phase confidence from which a window's own downbeat beats the middle grid's. */
  private const val LOCAL_BAR_CONFIDENCE = 0.2f

  /** How far before the stated duration a tail window may stop and still count as reaching it. */
  private const val TAIL_END_SLACK_MS = 2_500L

  /** How long a decode waits for output when it has no input to give: short, the codec is busy. */
  private const val OUTPUT_WAIT_US = 2_000L

  /** Silence threshold, about -50 dBFS RMS. */
  private const val SILENCE_RMS = 0.0032f

  /**
   * Hard cap on bytes fetched for analysis: a 10-minute song at 160 kbit/s. A file cut short looks
   * like a song that ends early, so a tail window that stops before the end is discarded anyway.
   */
  private const val MAX_FETCH_BYTES = 12L * 1024 * 1024
  private const val MIN_VOCAL_SEGMENT_MS = 1_500L

  fun analyzeUri(
    context: Context,
    uri: Uri,
    shouldCancel: () -> Boolean = { false },
  ): Result? =
    analyzeSource(shouldCancel = shouldCancel) { extractor ->
      extractor.setDataSource(context, uri, null)
    }

  /**
   * @param result null when the (possibly partial) data couldn't be analyzed.
   * @param complete true when the copied bytes are known to be the whole stream — only then is a
   *   failed analysis worth negative-caching.
   */
  class CachedAnalysis(val result: Result?, val complete: Boolean)

  /**
   * Fetches the track through the given data-source chain into a temp file and analyzes that.
   * Cached data is served locally; otherwise this costs one audio download — once per track, results
   * are stored in the DB.
   */
  @UnstableApi
  fun analyzeStream(
    dataSourceFactory: androidx.media3.datasource.DataSource.Factory,
    mediaId: String,
    tempDir: java.io.File,
    shouldCancel: () -> Boolean = { false },
    /**
     * How much of the stream to read: the network cap by default (a whole song on a pacing host
     * earned 429s), the whole file for a downloaded one: a 6-minute 24-bit FLAC is ~100 MB and
     * cutting it at 12 MB left no end, no last voice and no sections.
     */
    maxBytes: Long = MAX_FETCH_BYTES,
    /**
     * Blocks while the phone is wanted by something else. Asked between the steps of the analysis,
     * never during the fetch: a connection left open for a minute is dropped by its host, and the
     * song would count as cut short.
     */
    waitTurn: () -> Unit = {},
  ): CachedAnalysis? =
    fetched(dataSourceFactory, mediaId, tempDir, shouldCancel, maxBytes) { file, complete, fetchNote ->
      val result =
        analyzeSource(shouldCancel = { waitTurn(); shouldCancel() }) { extractor -> extractor.setDataSource(file.absolutePath) }
      CachedAnalysis(result?.let { it.copy(phaseNote = listOf(it.phaseNote, fetchNote).filter { n -> n.isNotBlank() }.joinToString("; ")) }, complete)
    }

  /** [analyzeStream] without the tracker: the song's attacks and loudness alone, for [retimed]. */
  @UnstableApi
  fun listenStream(
    dataSourceFactory: androidx.media3.datasource.DataSource.Factory,
    mediaId: String,
    tempDir: java.io.File,
    shouldCancel: () -> Boolean = { false },
    maxBytes: Long = MAX_FETCH_BYTES,
    waitTurn: () -> Unit = {},
  ): Listened? =
    fetched(dataSourceFactory, mediaId, tempDir, shouldCancel, maxBytes) { file, complete, fetchNote ->
      listen({ it.setDataSource(file.absolutePath) }, complete, fetchNote) { waitTurn(); shouldCancel() }
    }

  fun listenUri(context: Context, uri: Uri, shouldCancel: () -> Boolean = { false }): Listened? =
    listen({ it.setDataSource(context, uri, null) }, complete = true, note = "", shouldCancel)

  private fun listen(setSource: (MediaExtractor) -> Unit, complete: Boolean, note: String, shouldCancel: () -> Boolean): Listened? {
    val extractor = MediaExtractor()
    try {
      if (shouldCancel()) return null
      setSource(extractor)
      val format = selectAudio(extractor) ?: return null
      val from = System.nanoTime()
      var pulse: SongPulse? = null
      var features: SongStructure.Features? = null
      var frames = 0L
      var rateHeard = 0
      val whole = decodeSong(extractor, format, shouldCancel) { mono, rate, _ ->
        (pulse ?: SongPulse(rate).also { pulse = it }).add(mono)
        (features ?: SongStructure.Features(rate).also { features = it }).add(mono)
        frames += mono.size
        rateHeard = rate
      }
      if (shouldCancel()) return null
      // As the analysis states it: the file's own length.
      val durationMs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1000 else frames * 1000 / maxOf(1, rateHeard)
      return Listened(pulse ?: return null, features ?: return null, durationMs, complete && whole, listOf("decode %.1f s".format((System.nanoTime() - from) / 1e9), note).filter { it.isNotBlank() }.joinToString("; "))
    } catch (e: Exception) {
      Timber.tag(TAG).w(e, "The song could not be gone through")
      return null
    } finally {
      extractor.release()
    }
  }

  /** The first audio track, selected. */
  private fun selectAudio(extractor: MediaExtractor): MediaFormat? {
    for (i in 0 until extractor.trackCount) {
      val f = extractor.getTrackFormat(i)
      if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
        extractor.selectTrack(i)
        return f
      }
    }
    return null
  }

  /** The whole song block by block, on its own clock: AAC without what its encoder put before it, and by its samples from there on (no time then: -1). */
  private fun decodeSong(extractor: MediaExtractor, format: MediaFormat, shouldCancel: () -> Boolean, onBlock: (FloatArray, Int, Long) -> Unit): Boolean {
    val late = AacClock.lateMs(format)
    var drop = -1
    return decodeEach(extractor, format, shouldCancel) { block, rate, ptsUs ->
      if (drop < 0) drop = (late ?: 0) * rate / 1000
      val skip = minOf(drop, block.size)
      drop -= skip
      onBlock(if (skip == 0) block else block.copyOfRange(skip, block.size), rate, if (late == null) ptsUs else -1L)
    }
  }

  /** The song's stream in a file of its own while [use] reads it, with whether it is all there. */
  @UnstableApi
  private fun <T> fetched(
    dataSourceFactory: androidx.media3.datasource.DataSource.Factory,
    mediaId: String,
    tempDir: java.io.File,
    shouldCancel: () -> Boolean,
    maxBytes: Long,
    use: (java.io.File, Boolean, String) -> T?,
  ): T? {
    val tempFile = java.io.File(tempDir, "beat_${mediaId.hashCode()}.tmp")
    val fetchStart = System.nanoTime()
    try {
      var copied = 0L
      var reachedEnd = false
      val source = dataSourceFactory.createDataSource()
      try {
        // The same seed address the player's items carry (MediaItemExt.playbackSeedUri). A bare id
        // has no scheme: whenever the resolver answered "it is on the phone" and passed the spec on
        // unchanged, DefaultDataSource opened it as a local file — "analysis fetch for X stopped at
        // 0 bytes: FileNotFoundException: X: open failed: ENOENT" for the whole queue after a song
        // was reloaded from YouTube. The player's own items go through the cache on that path.
        val seed =
          if (Uri.parse(mediaId).scheme == null) "https://music.youtube.com/watch?v=${Uri.encode(mediaId)}"
          else mediaId
        source.open(DataSpec.Builder().setUri(Uri.parse(seed)).setKey(mediaId).build())
        java.io.FileOutputStream(tempFile).use { out ->
          val buf = ByteArray(64 * 1024)
          while (copied < maxBytes) {
            if (shouldCancel()) {
              Timber.tag(TAG).d("Stream fetch for %s cancelled at %d bytes", mediaId, copied)
              return null
            }
            val read = source.read(buf, 0, buf.size)
            if (read == C.RESULT_END_OF_INPUT) {
              reachedEnd = true
              break
            }
            out.write(buf, 0, read)
            copied += read
          }
        }
      } catch (e: Exception) {
        Timber.tag(TAG)
          .d("Stream fetch for %s stopped at %d bytes (%s)", mediaId, copied, e.message)
        // Release builds do not show Timber: without this, a song that is never analyzed says
        // nothing about why (a refused URL, a resolution that found no stream, a dropped network).
        android.util.Log.i(
          "Automix",
          "analysis fetch for $mediaId stopped at $copied bytes: ${e.javaClass.simpleName}: ${e.message}",
        )
      } finally {
        try {
          source.close()
        } catch (_: Exception) {}
      }

      Timber.tag(TAG).d("Stream fetch for %s: %d bytes, complete=%s", mediaId, copied, reachedEnd)
      if (copied < 256 * 1024) return null

      if (shouldCancel()) return null
      // Where the time went, in the log: on the phone a song took 30-120 s against 4 s on the PC.
      return use(tempFile, reachedEnd, "fetch %.1f MB in %.1f s".format(copied / 1e6, (System.nanoTime() - fetchStart) / 1e9))
    } finally {
      tempFile.delete()
    }
  }

  /**
   * Measures the start and/or the end of the stream actually played (e.g. a lossless file of the
   * song analyzed from YouTube) with the tempo already known, reading only what [source] holds.
   */
  fun probe(
    source: MediaDataSource,
    knownBpm: Float,
    head: Boolean,
    tail: Boolean,
    durationHintMs: Long = 0L,
    shouldCancel: () -> Boolean = { false },
  ): Result? =
    analyzeSource(
      knownBpm = knownBpm,
      wantMiddle = false,
      wantHead = head,
      wantTail = tail,
      durationHintMs = durationHintMs,
      shouldCancel = shouldCancel,
    ) { extractor ->
      extractor.setDataSource(source)
    }

  /**
   * A stretch of a song ([startMs], [lengthMs]) decoded to mono, with where it really starts (ms):
   * for lining two songs' beats up right where they are mixed. Null when not readable (not cached).
   */
  fun decodeWindow(source: MediaDataSource, startMs: Long, lengthMs: Long, shouldCancel: () -> Boolean = { false }): Pair<MonoPcm, Long>? {
    val extractor = MediaExtractor()
    try {
      extractor.setDataSource(source)
      val format = selectAudio(extractor) ?: return null
      val startUs = startMs.coerceAtLeast(0) * 1000
      extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
      if (extractor.sampleTime in 0 until startUs - 3_000_000) {
        while (extractor.sampleTime in 0 until startUs - 500_000) {
          if (!extractor.advance() || shouldCancel()) break
        }
      }
      if (extractor.sampleTime < 0) return null
      val actualStartMs = max(0L, extractor.sampleTime) / 1000
      return decodeMono(extractor, format, lengthMs * 1000, shouldCancel)?.let { it to actualStartMs }
    } catch (e: Exception) {
      Timber.tag(TAG).d("Window at %d ms not readable (%s)", startMs, e.message)
      return null
    } finally {
      extractor.release()
    }
  }

  private fun analyzeSource(
    knownBpm: Float? = null,
    wantMiddle: Boolean = true,
    wantHead: Boolean = true,
    wantTail: Boolean = true,
    /** The real length when known (the player's): a stream header can misstate it. */
    durationHintMs: Long = 0L,
    shouldCancel: () -> Boolean = { false },
    setSource: (MediaExtractor) -> Unit,
  ): Result? {
    val extractor = MediaExtractor()
    try {
      if (shouldCancel()) return null
      setSource(extractor)

      val format = selectAudio(extractor) ?: return null
      val headerUs =
        if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION)
        else 0L
      val notes = ArrayList<String>()
      val durationUs =
        if (durationHintMs > 0 && abs(headerUs / 1000 - durationHintMs) > 3_000) {
          notes += "header says ${headerUs / 1000} ms, using $durationHintMs ms"
          durationHintMs * 1000
        } else {
          headerUs
        }

      val decodeStart = System.nanoTime()
      fun window(startUs: Long, lengthUs: Long): Pair<MonoPcm, Long>? {
        if (shouldCancel()) return null
        return try {
          extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
          // A file without a seek index (a WebM fetched in part, a FLAC without a seek table) lands
          // back at its start: walk the compressed samples, without decoding, to the window.
          if (extractor.sampleTime in 0 until startUs - 3_000_000) {
            while (extractor.sampleTime in 0 until startUs - 500_000) {
              if (!extractor.advance() || shouldCancel()) break
            }
          }
          if (extractor.sampleTime < 0 && startUs > 0) {
            notes += "no data at ${startUs / 1000} ms"
            return null
          }
          // A YouTube WebM (no seek index) reports no sample time right after a seek, even to its
          // own start: the data there is the first 20 s all the same, and reading it was what
          // measured the head grid and the song's sections. Failing here left songs the phone
          // could not section (entry points fell back to 0 s) and with no head anchor.
          val actualStartMs = max(0L, extractor.sampleTime) / 1000
          decodeMono(extractor, format, lengthUs, shouldCancel)?.let { it to actualStartMs }
        } catch (e: Exception) {
          Timber.tag(TAG).d("Window at %d us not readable (%s)", startUs, e.message)
          null
        }
      }

      // A whole analysis decodes the song once: its windows are cut from that decode as it goes, and
      // its sections measured on it (WindowCollector). Before, the windows were decoded one by one
      // first, then the whole song for the sections: on the phone the windows were a median 4.6 s
      // (up to 15 s) of a 26 s analysis, the whole-song decode 14 s (up to 48 s).
      val single = wantHead && wantMiddle && wantTail
      var wholeFeatures: SongStructure.Features? = null
      var pulse: SongPulse? = null
      var wholeOk = false
      var chunkNs = 0L
      var chunks = 0
      var decodeNote = ""
      val head: Pair<MonoPcm, Long>?
      val middle: Pair<MonoPcm, Long>?
      val tail: Pair<MonoPcm, Long>?
      var voiceHead: MonoPcm? = null
      var voiceTail: Pair<MonoPcm, Long>? = null
      if (single) {
        val collect = WindowCollector(durationUs / 1000, HEAD_WINDOW_US / 1000, WINDOW_US / 1000, TAIL_WINDOW_US / 1000, VOICE_HEAD_MS, VOICE_TAIL_MS)
        wholeOk =
          decodeSong(extractor, format, shouldCancel) { mono, rate, ptsUs ->
            val t0 = System.nanoTime()
            collect.add(mono, rate, ptsUs)
            (wholeFeatures ?: SongStructure.Features(rate).also { wholeFeatures = it }).add(mono)
            (pulse ?: SongPulse(rate).also { pulse = it }).add(mono)
            chunkNs += System.nanoTime() - t0
            chunks++
          }
        if (shouldCancel()) return null
        // Where the time goes on the phone: the codec, or the measuring done on what it gives.
        decodeNote = "decoded %.0f s in %d buffers, %.1f s of it measuring; clock end %d ms%s".format(
          collect.decodedMs / 1000.0, chunks, chunkNs / 1e9, collect.endedAtMs, AacClock.lateMs(format)?.let { ", AAC %d ms late".format(it) } ?: "")
        head = if (durationUs > HEAD_WINDOW_US) collect.head()?.let { it to 0L } else null
        voiceHead = collect.voiceHead()
        // Only an end that reaches the song's end says where its last line is, as for the tail.
        voiceTail = collect.voiceTail()?.takeIf { (pcm, startMs) -> startMs + pcm.durationMs >= durationUs / 1000 - TAIL_END_SLACK_MS }
        middle = collect.middle()
        if (middle == null) {
          notes += "decode stopped at ${collect.decodedMs} ms, before the middle"
          return null
        }
        tail =
          if (durationUs > TAIL_WINDOW_US) {
            collect.tail()?.takeIf { (pcm, startMs) ->
              val reaches = startMs + pcm.durationMs >= durationUs / 1000 - TAIL_END_SLACK_MS
              if (!reaches) notes += "decode stopped at ${collect.decodedMs} ms, before the end ${durationUs / 1000}: no tail"
              reaches
            } ?: run {
              if (notes.none { it.startsWith("decode stopped") }) notes += "tail not readable"
              null
            }
          } else null
      } else {
          // The start first: some files cannot seek back to their beginning once read further on.
          head = if (wantHead && durationUs > HEAD_WINDOW_US) window(0L, HEAD_WINDOW_US) else null
          middle =
            if (wantMiddle) window(max(0L, durationUs / 2 - WINDOW_US / 2), WINDOW_US) else null
          if (wantMiddle && middle == null) return null
          // Only a tail that reaches the real end tells where the song ends: in a file cut short the
          // data runs out mid-song, which would read as the song's last sound.
          tail =
            if (wantTail && durationUs > TAIL_WINDOW_US) {
              window(durationUs - TAIL_WINDOW_US, TAIL_WINDOW_US)?.takeIf { (pcm, startMs) ->
                val reaches = startMs + pcm.durationMs >= durationUs / 1000 - TAIL_END_SLACK_MS
                if (!reaches) notes += "tail ${startMs}..${startMs + pcm.durationMs} ms stops before the end ${durationUs / 1000}: ignored"
                reaches
              } ?: run {
                if (notes.none { it.startsWith("tail") }) notes += "tail not readable"
                null
              }
            } else null
      }
      if (shouldCancel()) return null
      val beatsStart = System.nanoTime()

      val result =
        analyzePcm(
          Windows(
            durationMs = durationUs / 1000,
            middle = middle?.first,
            middleStartMs = middle?.second ?: 0L,
            head = head?.first,
            headStartMs = head?.second ?: 0L,
            tail = tail?.first,
            tailStartMs = tail?.second ?: 0L,
            voiceHead = voiceHead,
            voiceTail = voiceTail?.first,
            voiceTailStartMs = voiceTail?.second ?: 0L,
            note = notes.joinToString("; "),
            pulse = pulse,
          ),
          knownBpm,
          shouldCancel,
        ) ?: return null
      val sectionsStart = System.nanoTime()
      fun timing(sectionsToo: Boolean) =
        (if (single) "decode %.1f s, beats %.1f s" else "windows %.1f s, beats %.1f s").format((beatsStart - decodeStart) / 1e9, (sectionsStart - beatsStart) / 1e9) +
          if (sectionsToo) ", sections %.1f s".format((System.nanoTime() - sectionsStart) / 1e9) else ""
      // Its sections, from the loudness per band measured in the same decode, on the grid just found.
      if (shouldCancel()) return null
      if (!single || tail == null || result.bpm <= 0f) return result.copy(sections = SongStructure.withVoices(result.sections, result.tailVoices))
      val anchor = (result.headAnchorMs ?: result.downbeatOffsetMs ?: result.firstBeatOffsetMs).toDouble()
      val sections = wholeFeatures?.takeIf { wholeOk }?.let { sectionsOf(it, result.bpm, anchor, durationUs / 1000, shouldCancel) }
      if (shouldCancel()) return null
      return result.copy(sections = SongStructure.withVoices(sections, result.tailVoices), phaseNote = listOf(result.phaseNote, timing(true), decodeNote).filter { it.isNotBlank() }.joinToString("; "))
    } catch (e: Exception) {
      Timber.tag(TAG).w(e, "Beat analysis failed")
      return null
    } finally {
      extractor.release()
    }
  }

  private class LocalGrid(val beatMs: Double, val spectrum: BeatDsp.Spectrum, val startMs: Long)

  /** Everything from the decoded windows; pure, so unit tests can feed it synthetic songs. */
  fun analyzePcm(
    windows: Windows,
    knownBpm: Float? = null,
    shouldCancel: () -> Boolean = { false },
  ): Result? {
    if (shouldCancel()) return null
    tracker?.let { t ->
      val grid =
        try {
          trackedGrid(windows, t, shouldCancel)
        } catch (e: Throwable) {
          Timber.tag(TAG).w(e, "Beat tracker failed, onset statistics instead")
          null
        }
      // A probe measures where the bars of a known grid fall on another file: bars counted at
      // another tempo would be stepped at the known one, and drift off it.
      if (shouldCancel()) return null
      val sameTempo =
        windows.middle != null || knownBpm == null || grid == null ||
          abs(60_000.0 / grid.periodMs / knownBpm - 1) <= MAX_PROBE_TEMPO_OFF
      if (grid != null && sameTempo) {
        return finish(windows, grid, tracked = true, shouldCancel = shouldCancel)
      }
    }
    if (shouldCancel()) return null
    val midSpectrum = windows.middle?.let { BeatDsp.spectrum(it) }

    var periodMs: Double
    var confidence: Float
    if (midSpectrum != null) {
      val (periodFrames, conf) =
        BeatDsp.tempoPeriod(midSpectrum.flux, midSpectrum.frameRate) ?: return null
      periodMs = midSpectrum.frameToMs(periodFrames.toDouble())
      confidence = conf
    } else if (knownBpm != null && knownBpm > 0f) {
      periodMs = 60_000.0 / knownBpm
      confidence = 1f
    } else {
      return null
    }
    // Octave-fold into the canonical range.
    while (60_000.0 / periodMs < MIN_CANONICAL_BPM) periodMs /= 2
    while (60_000.0 / periodMs >= MAX_CANONICAL_BPM) periodMs *= 2

    val headSpectrum = windows.head?.let { BeatDsp.spectrum(it) }
    val tailSpectrum = windows.tail?.let { BeatDsp.spectrum(it) }
    if (midSpectrum != null) {
      // The autocorrelation peak is good to ~0.3 %, which over three minutes is half a beat:
      // sharpen it with combs over every window, then with beats minutes apart.
      val spectra = listOfNotNull(midSpectrum, headSpectrum, tailSpectrum)
      fun score(p: Double): Double =
        spectra.sumOf { s ->
          (BeatDsp.beatPhase(s.flux, s.msToFrame(p), spread = 0.0)?.strength ?: 0f).toDouble()
        }
      var best = periodMs
      var bestScore = score(periodMs)
      for (step in -30..30) {
        val p = periodMs * (1 + step * 0.0005)
        val sc = score(p)
        if (sc > bestScore) {
          bestScore = sc
          best = p
        }
      }
      periodMs = best
    }

    // Middle grid: beat phase and bar phase.
    var midBeatMs: Double? = null
    var midDownbeatMs: Double? = null
    if (midSpectrum != null) {
      val periodFrames = midSpectrum.msToFrame(periodMs)
      val comb = BeatDsp.beatPhase(midSpectrum.flux, periodFrames) ?: return null
      midBeatMs = windows.middleStartMs + midSpectrum.frameToMs(comb.phaseFrames)
    }
    val key = windows.middle?.let { BeatDsp.keyOf(it) }

    // Local beat grids where the mixes happen.
    fun local(spectrum: BeatDsp.Spectrum?, startMs: Long): LocalGrid? {
      spectrum ?: return null
      val periodFrames = spectrum.msToFrame(periodMs)
      val comb = BeatDsp.beatPhase(spectrum.flux, periodFrames) ?: return null
      if (comb.strength < MIN_LOCAL_BEAT_STRENGTH) return null
      return LocalGrid(startMs + spectrum.frameToMs(comb.phaseFrames), spectrum, startMs)
    }
    var headGrid = local(headSpectrum, windows.headStartMs)
    var tailGrid = local(tailSpectrum, windows.tailStartMs)

    // Two local beats minutes apart pin the period far tighter than any one window can.
    if (headGrid != null && tailGrid != null) {
      val span = tailGrid.beatMs - headGrid.beatMs
      val beats = (span / periodMs).roundToLong()
      if (beats > 16) {
        val refined = span / beats
        if (abs(refined / periodMs - 1) < 0.001) {
          periodMs = refined
          headGrid = local(headSpectrum, windows.headStartMs) ?: headGrid
          tailGrid = local(tailSpectrum, windows.tailStartMs) ?: tailGrid
        }
      }
    }

    // Beat or offbeat: one decision for the whole song, every window voting on the same grid, so
    // the start and the end can never sit half a beat apart from each other.
    val reference = midBeatMs ?: headGrid?.beatMs ?: tailGrid?.beatMs
    var phaseNote = ""
    if (reference != null) {
      // Each window's beat on the reference grid's side (a comb may have locked on the offbeat).
      fun aligned(beatMs: Double): Double {
        val rel = positiveMod(beatMs - reference, periodMs)
        return if (rel > periodMs / 4 && rel < periodMs * 3 / 4) beatMs - periodMs / 2 else beatMs
      }
      var onBeat = 0.0
      var offBeat = 0.0
      val votes = ArrayList<String>()
      fun vote(name: String, spectrum: BeatDsp.Spectrum?, startMs: Long, beatMs: Double?) {
        if (spectrum == null || beatMs == null) return
        val (a, b) =
          BeatDsp.halfBeatScores(
            spectrum,
            spectrum.msToFrame(positiveMod(aligned(beatMs) - startMs, periodMs)),
            spectrum.msToFrame(periodMs),
          )
        onBeat += a
        offBeat += b
        votes += "%s %.2f/%.2f".format(name, a, b)
      }
      vote("mid", midSpectrum, windows.middleStartMs, midBeatMs)
      vote("head", headGrid?.spectrum, windows.headStartMs, headGrid?.beatMs)
      vote("tail", tailGrid?.spectrum, windows.tailStartMs, tailGrid?.beatMs)
      val shift = if (offBeat > onBeat * 1.05) periodMs / 2 else 0.0
      val margin = if (onBeat + offBeat > 0) abs(onBeat - offBeat) / (onBeat + offBeat) else 0.0
      // Too close to call: a mix on the beat could land on the offbeat. Better smooth.
      if (margin < MIN_HALF_BEAT_MARGIN) confidence = minOf(confidence, 0.2f)
      midBeatMs = midBeatMs?.let { aligned(it) + shift }
      headGrid = headGrid?.let { LocalGrid(aligned(it.beatMs) + shift, it.spectrum, it.startMs) }
      tailGrid = tailGrid?.let { LocalGrid(aligned(it.beatMs) + shift, it.spectrum, it.startMs) }
      phaseNote =
        "${if (shift > 0) "offbeat->shifted" else "on beat"} margin %.2f [%s]"
          .format(margin, votes.joinToString(", "))
    }
    if (midSpectrum != null && midBeatMs != null) {
      val periodFrames = midSpectrum.msToFrame(periodMs)
      val phaseFrames = midSpectrum.msToFrame(positiveMod(midBeatMs - windows.middleStartMs, periodMs))
      val bar = BeatDsp.downbeatPhase(midSpectrum, phaseFrames, periodFrames)
      midDownbeatMs = windows.middleStartMs + midSpectrum.frameToMs(phaseFrames) + (bar?.first ?: 0) * periodMs
      phaseNote += " bar ${bar?.first ?: "?"} conf %.2f".format(bar?.second ?: 0f)
    }

    // Bar phase of a local grid: from the middle grid's bars when known, else its own.
    fun localDownbeat(grid: LocalGrid?): Double? {
      grid ?: return null
      val barMs = periodMs * 4
      val periodFrames = grid.spectrum.msToFrame(periodMs)
      val phaseFrames = grid.spectrum.msToFrame(positiveMod(grid.beatMs - grid.startMs, periodMs))
      val bar = BeatDsp.downbeatPhase(grid.spectrum, phaseFrames, periodFrames)
      if (bar != null && (bar.second >= LOCAL_BAR_CONFIDENCE || midDownbeatMs == null)) {
        return grid.startMs + grid.spectrum.frameToMs(phaseFrames) + bar.first * periodMs
      }
      if (midDownbeatMs != null) {
        return (0 until 4)
          .map { grid.beatMs + it * periodMs }
          .minByOrNull { candidate ->
            val offset = ((candidate - midDownbeatMs) % barMs + barMs) % barMs
            minOf(offset, barMs - offset)
          }
      }
      return grid.beatMs
    }
    val headAnchor = localDownbeat(headGrid)
    val tailAnchor = localDownbeat(tailGrid)

    return finish(
      windows,
      Grid(
        periodMs = periodMs,
        confidence = confidence,
        midBeatMs = midBeatMs,
        midDownbeatMs = midDownbeatMs,
        headAnchor = headAnchor,
        tailAnchor = tailAnchor,
        headBeatMs = headGrid?.beatMs,
        tailBeatMs = tailGrid?.beatMs,
        key = key,
        phaseNote = phaseNote,
      ),
      shouldCancel = shouldCancel,
    )
  }

  /** What a beat grid gives, from either way of finding it. */
  private const val MAX_PROBE_TEMPO_OFF = 0.02

  private class Grid(
    val periodMs: Double,
    val confidence: Float,
    val midBeatMs: Double?,
    val midDownbeatMs: Double?,
    val headAnchor: Double?,
    val tailAnchor: Double?,
    val headBeatMs: Double?,
    val tailBeatMs: Double?,
    val key: Pair<Int, Boolean>?,
    val phaseNote: String,
  )

  /** Mix points, silences and the result, from a beat grid. */
  private fun finish(
    windows: Windows,
    g: Grid,
    tracked: Boolean = false,
    shouldCancel: () -> Boolean = { false },
  ): Result? {
    if (shouldCancel()) return null
    val periodMs = g.periodMs
    val confidence = g.confidence
    val midBeatMs = g.midBeatMs
    val midDownbeatMs = g.midDownbeatMs
    val headAnchor = g.headAnchor
    val tailAnchor = g.tailAnchor
    val key = g.key
    val phaseNote = g.phaseNote
    val firstSound = windows.head?.let { firstSoundMs(it, windows.headStartMs) }
    val lastSound = windows.tail?.let { lastSoundMs(it, windows.tailStartMs) }
    // Voices at the start and the end: none in a window means before (or after) it.
    val detector = vocals
    val voiceStart = System.nanoTime()
    val voiceHeadStart = if (windows.voiceHead != null) 0L else windows.headStartMs
    val firstVocal =
      (windows.voiceHead ?: windows.head)?.let { head ->
        detector?.let { d ->
          runCatching { d.vocals(head, shouldCancel, stopAfterFirstLongMs = MIN_VOCAL_SEGMENT_MS) }.getOrNull()?.let { v ->
            if (shouldCancel()) return null
            // A shout or a sample in the intro is not the first line: one of 1.5 s at least. Shorter
            // lines just before it (4 s or less apart) are its start: "WAP WAP" sings from 17.3 s, a
            // line of 1.47 s, and the blend took its first line for 21.3 s, over the outgoing voice.
            v.indexOfFirst { it.last - it.first >= MIN_VOCAL_SEGMENT_MS }.takeIf { it >= 0 }?.let { i ->
              var j = i
              while (j > 0 && v[j].first - v[j - 1].last <= 4_000 && v[j - 1].last - v[j - 1].first >= 700) j--
              v[j].first + voiceHeadStart
            } ?: (voiceHeadStart + head.durationMs)
          }
        }
      }
    if (shouldCancel()) return null
    val voiceTailStart = if (windows.voiceTail != null) windows.voiceTailStartMs else windows.tailStartMs
    var tailVoices: SongStructure.Voices? = null
    val lastVocal =
      (windows.voiceTail ?: windows.tail)?.let { tail ->
        detector?.let { d ->
          val breaths = ArrayList<Long>()
          runCatching { d.vocals(tail, shouldCancel, breaths = breaths) }.getOrNull()?.let { v ->
            if (shouldCancel()) return null
            tailVoices = SongStructure.Voices(voiceTailStart, v.filter { it.last - it.first >= 200 }.map { (it.first + voiceTailStart)..(it.last + voiceTailStart) }, breaths.map { it + voiceTailStart })
            // Like the first line: a shout or a sample of a second (a techno vocal chop) is not a verse.
            v.lastOrNull { it.last - it.first >= MIN_VOCAL_SEGMENT_MS }?.last?.plus(voiceTailStart) ?: voiceTailStart
          }
        }
      }
    if (shouldCancel()) return null

    // Silero over the voice windows (~150 s of audio): its time on its own in the log.
    val voiceNote = if (detector != null) "voice %.1f s".format((System.nanoTime() - voiceStart) / 1e9) else ""

    // A bar grid near the start, best measured there.
    val headBars = headAnchor ?: midDownbeatMs ?: midBeatMs
    val tailBars = tailAnchor ?: midDownbeatMs ?: midBeatMs

    val mixIn =
      windows.head?.let { head ->
        detectIntroEnd(BeatDsp.energyEnvelope(head, ENERGY_BLOCK_MS), windows.headStartMs)
          // The body starts within the energy block that crossed the threshold.
          ?.let { raw ->
            if (headBars != null) snapUp((raw - ENERGY_BLOCK_MS).toDouble(), headBars, periodMs * 4)
            else raw.toDouble()
          }
          ?.roundToLong()
      }
    val mixOut =
      windows.tail?.let { tail ->
        detectOutroStart(
            BeatDsp.energyEnvelope(tail, ENERGY_BLOCK_MS),
            windows.tailStartMs,
            windows.durationMs,
          )
          ?.let { raw -> if (tailBars != null) snapNearest(raw.toDouble(), tailBars, periodMs * 4) else raw.toDouble() }
          ?.roundToLong()
      }

    val gridAnchor = midBeatMs ?: g.headBeatMs ?: g.tailBeatMs ?: return null
    val barAnchor = midDownbeatMs ?: headAnchor ?: tailAnchor
    return Result(
      bpm = (60_000.0 / periodMs).toFloat(),
      firstBeatOffsetMs = positiveMod(gridAnchor, periodMs).roundToLong(),
      confidence = confidence,
      mixInPointMs = mixIn,
      mixOutPointMs = mixOut,
      keyPitchClass = key?.first,
      keyIsMinor = key?.second,
      downbeatOffsetMs = barAnchor?.let { positiveMod(it, periodMs * 4).roundToLong() },
      headAnchorMs = headAnchor?.roundToLong(),
      tailAnchorMs = tailAnchor?.roundToLong(),
      firstSoundMs = firstSound,
      lastSoundMs = lastSound,
      durationMs = windows.durationMs,
      phaseNote = listOf(phaseNote, windows.note, voiceNote).filter { it.isNotBlank() }.joinToString("; "),
      firstVocalMs = firstVocal,
      lastVocalMs = lastVocal,
      tailVoices = tailVoices,
      tracked = tracked,
    )
  }

  /**
   * The beat tracker used by [analyzePcm] when set (Beat This!, loaded by the app); without it, or
   * when it finds too few beats, the onset statistics below are used.
   */
  @Volatile var tracker: BeatTracker? = null

  /** The voice detector (Silero VAD, loaded by the app): where songs sing, for the mix. */
  @Volatile var vocals: VocalDetector? = null

  /**
   * A beat grid from the tracker's beats: the tempo from a straight line through each window's
   * beats (missed beats skipped by their spacing), tightened by the beats counted between windows
   * minutes apart; the bars from where its downbeats fall on that grid.
   */
  private fun trackedGrid(
    windows: Windows,
    tracker: BeatTracker,
    shouldCancel: () -> Boolean = { false },
  ): Grid? {
    class Win(val name: String, val startMs: Long, val beats: DoubleArray, val downs: DoubleArray)
    fun trackWin(name: String, startMs: Long, pcm: MonoPcm?): Win? {
      if (pcm == null || shouldCancel()) return null
      val t = tracker.track(pcm, shouldCancel)
      return t?.let { Win(name, startMs, it.beatsMs, it.downbeatsMs) }
    }
    val wins =
      listOfNotNull(
          trackWin("mid", windows.middleStartMs, windows.middle),
          trackWin("head", windows.headStartMs, windows.head),
          trackWin("tail", windows.tailStartMs, windows.tail),
        )
        .filter { it.beats.size >= MIN_TRACKED_BEATS }
    if (shouldCancel() || wins.isEmpty()) return null
    val ibis = wins.flatMap { w -> (1 until w.beats.size).map { w.beats[it] - w.beats[it - 1] } }.sorted()
    var period = ibis[ibis.size / 2]
    if (period < 200 || period > 2_000) return null

    class Fit(val win: Win, val period: Double, val firstMs: Double, val onGrid: Double, /** The window its beats are counted from, when its own do not say. */ val led: Fit? = null)
    fun fit(w: Win, p: Double): Fit {
      // The grid's phase from all beats at once (a circular mean), then each beat's number on it:
      // a stray beat between two others, or a missed one, does not shift the rest.
      var sx = 0.0
      var sy = 0.0
      for (t in w.beats) {
        sx += kotlin.math.cos(2 * Math.PI * t / p)
        sy += kotlin.math.sin(2 * Math.PI * t / p)
      }
      var phase = kotlin.math.atan2(sy, sx) / (2 * Math.PI) * p
      var slope = p
      var inliers = IntArray(0)
      repeat(3) {
        val k = DoubleArray(w.beats.size) { i -> Math.round((w.beats[i] - phase) / slope).toDouble() }
        inliers =
          w.beats.indices.filter { i -> abs(w.beats[i] - (phase + k[i] * slope)) < ON_GRID_MS }.toIntArray()
        if (inliers.size < 4) return Fit(w, p, w.startMs + phase, inliers.size.toDouble() / w.beats.size)
        val mk = inliers.map { k[it] }.average()
        val mt = inliers.map { w.beats[it] }.average()
        var sxy = 0.0
        var sxx = 0.0
        for (i in inliers) {
          sxy += (k[i] - mk) * (w.beats[i] - mt)
          sxx += (k[i] - mk) * (k[i] - mk)
        }
        if (sxx > 0) slope = sxy / sxx
        phase = mt - slope * mk
      }
      // Beat 0 of the grid near the window's first beat.
      val first = phase + Math.round((w.beats.first() - phase) / slope) * slope
      return Fit(w, slope, w.startMs + first, inliers.size.toDouble() / w.beats.size)
    }
    fun fitsAt(p: Double): List<Fit> {
      val first = wins.map { fit(it, p) }
      val mean = first.sumOf { it.period * it.win.beats.size } / first.sumOf { it.win.beats.size }
      return wins.map { fit(it, mean) }
    }
    fun onGrid(f: List<Fit>) = f.sumOf { it.onGrid * it.win.beats.size } / f.sumOf { it.win.beats.size }
    fun meanPeriod(p: Double) = wins.map { fit(it, p) }.let { f -> f.sumOf { it.period * it.win.beats.size } / f.sumOf { it.win.beats.size } }
    var start = period
    var fits = fitsAt(start)
    // The tracker's beats come in steps of 20 ms: from a spacing of 340 ms the line above does not
    // find the 334 ms of the song, 40 beats later it is most of a beat off ("no14", every beat on
    // 180 bpm, read as 176 with 0.31 of them on it); nor from the spacing of two windows counted at
    // different speeds. Only then every tempo is tried, and the one that holds the windows is kept.
    val searched = if (onGrid(fits) < SHAKY_GRID) searchPeriod { p ->
      val chance = 2 * ON_GRID_MS / p
      wins.sumOf { w ->
        val f = fit(w, p)
        if (abs(f.period / p - 1) < 0.01) ((f.onGrid - chance) / (1 - chance)).coerceAtLeast(0.0) * w.beats.size else 0.0
      }
    } else null
    if (searched != null) {
      val better = fitsAt(searched)
      if (onGrid(better) > onGrid(fits) + 0.15) { start = searched; fits = better }
    }
    val resolved = start != period
    period = meanPeriod(start)
    // Windows minutes apart pin the tempo far tighter than any one of them.
    val ordered = fits.sortedBy { it.firstMs }
    if (ordered.size >= 2) {
      val span = ordered.last().firstMs - ordered.first().firstMs
      val beats = (span / period).roundToLong()
      if (beats > 16) {
        val refined = span / beats
        // Only when the beat count between them is certain (a beat off over 400 is 0.25 %).
        if (abs(refined / period - 1) < 0.001) period = refined
      }
    }
    // The whole song says it better still, wherever its attacks come back at one tempo.
    val whole = windows.pulse?.periodMs(period)
    if (whole != null) {
      if (abs(whole / period - 1) > 0.0003) fits = wins.map { w ->
        // The tempo is known: only where each window's beats are on it is left to find.
        val sx = w.beats.sumOf { kotlin.math.cos(2 * Math.PI * it / whole) }
        val sy = w.beats.sumOf { kotlin.math.sin(2 * Math.PI * it / whole) }
        fun off(t: Double, at: Double) = t - at - Math.round((t - at) / whole) * whole
        var phase = kotlin.math.atan2(sy, sx) / (2 * Math.PI) * whole
        repeat(2) { w.beats.map { off(it, phase) }.filter { abs(it) < ON_GRID_MS }.let { if (it.size >= 4) phase += it.average() } }
        Fit(w, whole, w.startMs + phase + Math.round((w.beats.first() - phase) / whole) * whole, w.beats.count { abs(off(it, phase)) < ON_GRID_MS }.toDouble() / w.beats.size)
      }
      period = whole
      // One tempo all through is one line of beats: a window where the tracker groped (a breakdown,
      // drums in half time) is counted from the one that held best, bars too, not from what it
      // caught there, which put the end of a song a beat off its own middle.
      val surest = fits.maxByOrNull { it.onGrid } ?: return null
      if (surest.onGrid >= LEADING_GRID) fits = fits.map { f ->
        if (f.onGrid >= LEADING_GRID) f
        else Fit(f.win, whole, surest.firstMs + Math.round((f.firstMs - surest.firstMs) / whole) * whole, f.onGrid, led = surest)
      }
    }
    // (A window that does not hold the tempo searched for has no tempo of its own to compare.)
    val held = if (resolved) fits.filter { it.onGrid >= SHAKY_GRID }.ifEmpty { fits } else fits
    val spread = held.maxOf { it.period } / held.minOf { it.period } - 1
    // How sure the grid is, from the windows that have a beat: a window holding a breakdown (few
    // beats for its length, the tracker groping) says nothing about the grid, yet averaged in it
    // pulled a techno track with a steady kick under the blend threshold. Weighted by beats.
    fun lengthMs(w: Win): Double =
      when (w.name) {
        "mid" -> windows.middle?.durationMs
        "head" -> windows.head?.durationMs
        else -> windows.tail?.durationMs
      }?.toDouble() ?: 0.0
    val beating = fits.filter { f -> lengthMs(f.win) <= 0 || f.win.beats.size >= 0.6 * lengthMs(f.win) / period }
    val counted = beating.ifEmpty { fits }
    var confidence = counted.sumOf { it.onGrid * it.win.beats.size } / counted.sumOf { it.win.beats.size }
    // The tempo moves (live playing, rubato): a fixed grid does not hold across the song.
    if (spread > 0.02) confidence *= 0.5

    fun barAnchor(f: Fit): Double? {
      if (f.led != null) return barAnchor(f.led)?.let { it + Math.round((f.firstMs - it) / (4 * period)) * 4 * period }
      if (f.win.downs.isEmpty()) return null
      val votes = IntArray(4)
      for (d in f.win.downs) {
        val k = ((f.win.startMs + d - f.firstMs) / period).roundToLong()
        votes[(((k % 4) + 4) % 4).toInt()]++
      }
      val best = votes.indices.maxByOrNull { votes[it] } ?: return null
      return f.firstMs + best * period
    }
    val mid = fits.firstOrNull { it.win.name == "mid" }
    val head = fits.firstOrNull { it.win.name == "head" }
    val tail = fits.firstOrNull { it.win.name == "tail" }
    val midBar = mid?.let { barAnchor(it) }
    val key = windows.middle?.let { BeatDsp.keyOf(it) }
    val note =
      "beat this: " +
        fits.joinToString(", ") { "%s %d beats %.0f%% on grid".format(it.win.name, it.win.beats.size, it.onGrid * 100) } +
        (whole?.let { ", the whole song at %.2f bpm".format(60_000 / it) } ?: "")
    return Grid(
      periodMs = period,
      confidence = confidence.toFloat().coerceIn(0f, 1f),
      midBeatMs = mid?.firstMs ?: head?.firstMs ?: tail?.firstMs,
      midDownbeatMs = midBar,
      headAnchor = head?.let { barAnchor(it) },
      tailAnchor = tail?.let { barAnchor(it) },
      headBeatMs = head?.firstMs,
      tailBeatMs = tail?.firstMs,
      key = key,
      phaseNote = note,
    )
  }

  private fun positiveMod(value: Double, period: Double): Double = ((value % period) + period) % period

  /** The first grid point at or after [value]; a few ms of tolerance keep a point on itself. */
  internal fun snapUp(value: Double, anchor: Double, period: Double): Double {
    val k = ceil((value - anchor - 5) / period)
    return anchor + k * period
  }

  internal fun snapNearest(value: Double, anchor: Double, period: Double): Double {
    val k = floor((value - anchor) / period + 0.5)
    return anchor + k * period
  }

  private fun firstSoundMs(pcm: MonoPcm, startMs: Long): Long? {
    val env = BeatDsp.energyEnvelope(pcm, SOUND_BLOCK_MS)
    val threshold = max(SILENCE_RMS, 0.02f * BeatDsp.percentile(env, 0.9f))
    val i = env.indexOfFirst { it >= threshold }
    return if (i < 0) null else startMs + i.toLong() * SOUND_BLOCK_MS
  }

  private fun lastSoundMs(pcm: MonoPcm, startMs: Long): Long? {
    val env = BeatDsp.energyEnvelope(pcm, SOUND_BLOCK_MS)
    val threshold = max(SILENCE_RMS, 0.02f * BeatDsp.percentile(env, 0.9f))
    val i = env.indexOfLast { it >= threshold }
    return if (i < 0) null else startMs + (i + 1).toLong() * SOUND_BLOCK_MS
  }

  /** First block where energy reaches and sustains near body level. Null when the track starts hot. */
  private fun detectIntroEnd(env: FloatArray, startMs: Long): Long? {
    if (env.size < 8) return null
    val ref = BeatDsp.percentile(env, 0.75f)
    if (ref <= 0f) return null
    var candidate = -1
    for (i in 0 until env.size - 4) {
      if (
        env[i] >= 0.55f * ref &&
          env[i + 1] >= 0.4f * ref &&
          env[i + 2] >= 0.4f * ref &&
          env[i + 3] >= 0.4f * ref
      ) {
        candidate = i
        break
      }
    }
    if (candidate <= 1) return null // starts hot
    val ms = startMs + candidate.toLong() * ENERGY_BLOCK_MS
    return if (ms > MAX_INTRO_SKIP_MS) null else ms
  }

  /** Last moment the tail is still at body loudness. Null when loud almost to the end. */
  private fun detectOutroStart(env: FloatArray, windowStartMs: Long, durationMs: Long): Long? {
    if (env.size < 8 || durationMs <= 0) return null
    val ref = BeatDsp.percentile(env, 0.75f)
    if (ref <= 0f) return null
    var lastLoud = -1
    for (i in env.indices.reversed()) {
      if (env[i] >= 0.5f * ref) {
        lastLoud = i
        break
      }
    }
    if (lastLoud < 0) return null
    val ms = windowStartMs + (lastLoud + 1).toLong() * ENERGY_BLOCK_MS
    if (durationMs - ms < 3_000) return null
    return max(ms, durationMs - MAX_OUTRO_CUT_MS)
  }

  /**
   * Decodes the rest of the stream, handing each chunk over as mono with its rate, nothing kept.
   * False when it stopped early.
   */
  private fun decodeEach(
    extractor: MediaExtractor,
    format: MediaFormat,
    shouldCancel: () -> Boolean,
    onChunk: (FloatArray, Int, Long) -> Unit,
  ): Boolean {
    if (android.os.Build.VERSION.SDK_INT >= 35) {
      val from = extractor.sampleTime.coerceAtLeast(0L)
      val log = { text: String -> echo.music.iad1tya.playback.mix.MixDiagLog.log("codec", text) }
      when (BatchedDecoder.decode(extractor, format, shouldCancel, log, onChunk)) {
        BatchedDecoder.Outcome.DONE -> return true
        BatchedDecoder.Outcome.STOPPED -> return false
        // This decoder does not take batches: one packet a turn, from where it was.
        BatchedDecoder.Outcome.NOT_STARTED -> extractor.seekTo(from, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
      }
    }
    val mime = format.getString(MediaFormat.KEY_MIME) ?: return false
    val codec = MediaCodec.createDecoderByType(mime)
    try {
      codec.configure(format, null, null, 0)
      codec.start()
      var inputDone = false
      val info = MediaCodec.BufferInfo()
      var channels = 0
      var rate = 0
      while (true) {
        if (shouldCancel()) return false
        // Every free input buffer filled at once, without waiting; the output waited for only when
        // there was nothing to feed. Before: one packet a turn, then up to 10 ms waiting for output.
        // Whether that wait is what made 200 s of song take 14-48 s on the phone is not measured:
        // the analysis log now says how many buffers came and how long measuring them took.
        var fed = false
        while (!inputDone) {
          val inIndex = codec.dequeueInputBuffer(0)
          if (inIndex < 0) break
          val buffer = codec.getInputBuffer(inIndex)!!
          val size = extractor.readSampleData(buffer, 0)
          if (size < 0) {
            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            inputDone = true
          } else {
            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
            extractor.advance()
          }
          fed = true
        }
        val outIndex = codec.dequeueOutputBuffer(info, if (fed) 0L else OUTPUT_WAIT_US)
        if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) channels = 0
        if (outIndex >= 0) {
          if (info.size > 0) {
            if (channels == 0) {
              val outFormat = codec.outputFormat
              channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
              rate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            }
            val buf = codec.getOutputBuffer(outIndex)!!
            buf.position(info.offset)
            buf.limit(info.offset + info.size)
            buf.order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val shorts = buf.asShortBuffer()
            val frames = shorts.remaining() / channels
            val mono = FloatArray(frames)
            for (f in 0 until frames) {
              var acc = 0f
              for (c in 0 until channels) acc += shorts.get(f * channels + c) / 32768f
              mono[f] = acc / channels
            }
            onChunk(mono, rate, info.presentationTimeUs)
          }
          val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
          codec.releaseOutputBuffer(outIndex, false)
          if (end) return true
        }
      }
    } catch (e: Exception) {
      Timber.tag(TAG).d("Whole-song decode stopped (%s)", e.message)
      echo.music.iad1tya.playback.mix.MixDiagLog.log("codec", "analysis decode stopped: ${echo.music.iad1tya.playback.mix.MixDiagLog.codecText(e)}")
      return false
    } finally {
      try {
        codec.stop()
      } catch (_: Exception) {}
      codec.release()
    }
  }

  private fun decodeMono(
    extractor: MediaExtractor,
    format: MediaFormat,
    maxDurationUs: Long,
    shouldCancel: () -> Boolean = { false },
  ): MonoPcm? {
    val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
    val codec = MediaCodec.createDecoderByType(mime)
    val out = ArrayList<FloatArray>()
    var sampleRate = 0
    var decodedUs = 0L
    try {
      codec.configure(format, null, null, 0)
      codec.start()
      var inputDone = false
      var outputDone = false
      val info = MediaCodec.BufferInfo()

      while (!outputDone && decodedUs < maxDurationUs) {
        if (shouldCancel()) return null
        // Every free input buffer filled at once, without waiting; the output waited for only when
        // there was nothing to feed. Before: one packet a turn, then up to 10 ms waiting for output.
        // Whether that wait is what made 200 s of song take 14-48 s on the phone is not measured:
        // the analysis log now says how many buffers came and how long measuring them took.
        var fed = false
        while (!inputDone) {
          val inIndex = codec.dequeueInputBuffer(0)
          if (inIndex < 0) break
          val buffer = codec.getInputBuffer(inIndex)!!
          val size = extractor.readSampleData(buffer, 0)
          if (size < 0) {
            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            inputDone = true
          } else {
            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
            extractor.advance()
          }
          fed = true
        }

        val outIndex = codec.dequeueOutputBuffer(info, if (fed) 0L else OUTPUT_WAIT_US)
        if (outIndex >= 0) {
          if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
          if (info.size > 0) {
            val outFormat = codec.outputFormat
            val channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            sampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val buf = codec.getOutputBuffer(outIndex)!!
            buf.position(info.offset)
            buf.limit(info.offset + info.size)
            buf.order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val shorts = buf.asShortBuffer()
            val frames = shorts.remaining() / channels
            val mono = FloatArray(frames)
            for (f in 0 until frames) {
              var acc = 0f
              for (c in 0 until channels) acc += shorts.get(f * channels + c) / 32768f
              mono[f] = acc / channels
            }
            out.add(mono)
            decodedUs += frames * 1_000_000L / max(1, sampleRate)
          }
          codec.releaseOutputBuffer(outIndex, false)
        }
      }
    } catch (e: Exception) {
      Timber.tag(TAG).d("Decode stopped (%s)", e.message)
      echo.music.iad1tya.playback.mix.MixDiagLog.log("codec", "analysis decode stopped: ${echo.music.iad1tya.playback.mix.MixDiagLog.codecText(e)}")
      if (out.isEmpty()) return null
    } finally {
      try {
        codec.stop()
      } catch (_: Exception) {}
      codec.release()
    }
    if (sampleRate == 0 || out.isEmpty()) return null

    val total = out.sumOf { it.size }
    val samples = FloatArray(total)
    var pos = 0
    for (chunk in out) {
      chunk.copyInto(samples, pos)
      pos += chunk.size
    }
    return MonoPcm(samples, sampleRate).takeIf { it.samples.size >= BeatDsp.FFT_SIZE * 8 }
  }
}
