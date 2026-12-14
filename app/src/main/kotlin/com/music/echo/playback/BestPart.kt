package echo.music.iad1tya.playback

import android.content.Context
import echo.music.iad1tya.db.MusicDatabase
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber

/**
 * YouTube's "Most replayed" curve for a video: how much each [segmentMs] stretch
 * of it gets replayed, 0..1, start to end.
 */
data class Heatmap(val segmentMs: Long, val intensity: List<Float>) {
  val durationMs: Long
    get() = segmentMs * intensity.size
}

/** A single time-synced lyric line used for chorus detection and line snapping. */
data class BestPartLyricLine(val timeMs: Long, val text: String)

/** Where a song's best part starts, and what said so. */
data class BestPartStart(val startMs: Long, val source: Source) {
  enum class Source {
    /** The bump in YouTube's "Most replayed" curve. */
    HEATMAP,

    /** The first time the chorus comes round in the synced lyrics. */
    LYRICS,

    /** Neither had anything to say: a fixed point a way into the song. */
    FALLBACK,
  }
}

/**
 * Where a song's best part starts, worked out from YouTube's "Most replayed"
 * heatmap and/or synced lyrics.
 */
object BestPart {
  const val SKIP_HEAD_MS = 5_000L
  const val SKIP_TAIL_MS = 30_000L
  const val MIN_SONG_MS = 60_000L

  private const val MIN_MARKERS = 10
  private const val MIN_RISE = 0.08f
  private const val MIN_LIFT = 0.03f
  private const val SMOOTH_HALF_MS = 4_500.0
  private const val TREND_HALF_MS = 45_000.0
  private const val TREND_FLOOR = 0.05f
  private const val FALLBACK_SHARE = 0.30
  private const val FALLBACK_MIN_MS = 20_000L
  private const val FALLBACK_UNKNOWN_MS = 45_000L

  fun parseHeatmap(answer: JsonObject): Heatmap? {
    val entity =
      findAll(answer, "macroMarkersListEntity")
        .filterIsInstance<JsonObject>()
        .firstOrNull { it.obj("markersList")?.str("markerType") == "MARKER_TYPE_HEATMAP" }
        ?: return null
    val markers =
      (entity.obj("markersList")?.get("markers") as? JsonArray)
        ?.mapNotNull { element ->
          val marker = element as? JsonObject ?: return@mapNotNull null
          val start = marker.str("startMillis")?.toLongOrNull() ?: return@mapNotNull null
          val length = marker.str("durationMillis")?.toLongOrNull() ?: return@mapNotNull null
          val heat = marker.str("intensityScoreNormalized")?.toFloatOrNull() ?: return@mapNotNull null
          Triple(start, length, heat.coerceIn(0f, 1f))
        }
        ?.sortedBy { it.first } ?: return null
    if (markers.size < MIN_MARKERS) return null
    val segment = markers.map { it.second }.sorted()[markers.size / 2]
    if (segment <= 0) return null
    return Heatmap(segment, markers.map { it.third })
  }

  fun peakMs(heat: Heatmap, durationMs: Long = 0): Long? {
    val duration = durationMs.takeIf { it > 0 } ?: heat.durationMs
    val n = heat.intensity.size
    if (duration < MIN_SONG_MS || n < MIN_MARKERS) return null
    val seg = heat.segmentMs

    val half = (SMOOTH_HALF_MS / seg).roundToInt().coerceAtLeast(1)
    val smooth =
      FloatArray(n) { i ->
        var sum = 0f
        var count = 0
        for (j in (i - half).coerceAtLeast(0)..(i + half).coerceAtMost(n - 1)) {
          sum += heat.intensity[j]
          count++
        }
        sum / count
      }
    val wide = (TREND_HALF_MS / seg).roundToInt().coerceAtLeast(3)
    val trend =
      FloatArray(n) { i ->
        val from = (i - wide).coerceAtLeast(1)
        val to = (i + wide).coerceAtMost(n - 1)
        val window = (from..to).map { smooth[it] }.sorted()
        window[window.size / 2]
      }

    fun rise(i: Int) = smooth[i] / trend[i].coerceAtLeast(TREND_FLOOR) - 1f

    val head = maxOf(SKIP_HEAD_MS, 2 * seg)
    val candidates =
      (0 until n).filter { i -> i * seg >= head && i * seg <= duration - SKIP_TAIL_MS }
    if (candidates.isEmpty()) return null
    val peak = candidates.maxBy { rise(it) }
    if (rise(peak) < MIN_RISE || smooth[peak] - trend[peak] < MIN_LIFT) return null

    val floor = rise(peak) * 0.5f
    var start = peak
    while (start - 1 in candidates && rise(start - 1) >= floor) start--
    var jump = start
    for (i in start..peak) {
      if (heat.intensity[i] / trend[i].coerceAtLeast(TREND_FLOOR) - 1f >= floor) {
        jump = i
        break
      }
    }
    return jump * seg
  }

  fun chorusMs(lines: List<BestPartLyricLine>, durationMs: Long): Long? {
    if (durationMs in 1 until MIN_SONG_MS) return null
    val timed = lines.filter { it.timeMs >= 0 && it.text.isNotBlank() }
    if (timed.size < 4) return null
    val keys = timed.map { normalize(it.text) }
    val counts = keys.filter { it.length >= 4 }.groupingBy { it }.eachCount()
    val most = counts.values.maxOrNull() ?: return null
    if (most < 2) return null
    val limit = if (durationMs > 0) durationMs - SKIP_TAIL_MS else Long.MAX_VALUE
    val first =
      keys.indices.firstOrNull { i ->
        counts[keys[i]] == most && timed[i].timeMs >= SKIP_HEAD_MS && timed[i].timeMs <= limit
      } ?: return null
    var start = first
    while (start - 1 >= 0) {
      val count = counts[keys[start - 1]] ?: 0
      if (count < 2 || count < most - 1) break
      if (timed[start - 1].timeMs < SKIP_HEAD_MS || first - start >= 4) break
      start--
    }
    return timed[start].timeMs
  }

  fun snap(targetMs: Long, lineStarts: List<Long>): Long {
    lineStarts
      .filter { it in (targetMs - 4_000)..(targetMs + 1_500) }
      .minByOrNull { abs(it - targetMs) + if (it > targetMs) 1_500 else 0 }
      ?.let {
        return (it - 250).coerceAtLeast(0)
      }
    return (targetMs - 1_000).coerceAtLeast(0)
  }

  fun fallbackMs(durationMs: Long): Long =
    when {
      durationMs <= 0 -> FALLBACK_UNKNOWN_MS
      durationMs < MIN_SONG_MS -> 0L
      else ->
        maxOf(FALLBACK_MIN_MS, (durationMs * FALLBACK_SHARE).toLong())
          .coerceAtMost(durationMs - SKIP_TAIL_MS)
    }

  fun pick(heat: Heatmap?, lines: List<BestPartLyricLine>, durationMs: Long): BestPartStart {
    val lineStarts = lines.filter { it.timeMs >= 0 }.map { it.timeMs }
    heat?.let { peakMs(it, durationMs) }?.let {
      return BestPartStart(snap(it, lineStarts), BestPartStart.Source.HEATMAP)
    }
    chorusMs(lines, durationMs)?.let {
      return BestPartStart(snap(it, lineStarts), BestPartStart.Source.LYRICS)
    }
    return BestPartStart(fallbackMs(durationMs), BestPartStart.Source.FALLBACK)
  }

  private val LRC_TAG_REGEX = Regex("\\[(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?\\]")

  fun parseLrcLines(rawLyrics: String?): List<BestPartLyricLine> {
    if (rawLyrics.isNullOrBlank()) return emptyList()
    val result = mutableListOf<BestPartLyricLine>()
    for (rawLine in rawLyrics.lineSequence()) {
      val matches = LRC_TAG_REGEX.findAll(rawLine).toList()
      if (matches.isEmpty()) continue
      val text = LRC_TAG_REGEX.replace(rawLine, "").trim()
      if (text.isEmpty()) continue
      for (match in matches) {
        val minutes = match.groupValues[1].toLongOrNull() ?: continue
        val seconds = match.groupValues[2].toLongOrNull() ?: continue
        val fracStr = match.groupValues[3]
        val millis =
          when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
          }
        val timeMs = minutes * 60_000L + seconds * 1_000L + millis
        result.add(BestPartLyricLine(timeMs = timeMs, text = text))
      }
    }
    return result.sortedBy { it.timeMs }
  }

  private fun normalize(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

  private fun findAll(element: JsonElement, key: String): List<JsonElement> = buildList {
    fun walk(e: JsonElement) {
      when (e) {
        is JsonObject -> e.forEach { (k, v) -> if (k == key) add(v) else walk(v) }
        is JsonArray -> e.forEach(::walk)
        else -> Unit
      }
    }
    walk(element)
  }

  private fun JsonObject.obj(key: String): JsonObject? = get(key) as? JsonObject

  private fun JsonObject.str(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
}

/**
 * Resolves and caches songs' best part timestamps from YouTube's "Most replayed"
 * heatmap and/or synced lyrics in [MusicDatabase].
 */
object BestParts {
  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }
  private val httpClient =
    OkHttpClient.Builder()
      .connectTimeout(6, TimeUnit.SECONDS)
      .readTimeout(8, TimeUnit.SECONDS)
      .build()
  private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

  private val lock = Mutex()
  private var cacheFile: File? = null
  private val stored = ConcurrentHashMap<String, StoredHeat>()
  private val starts = ConcurrentHashMap<String, BestPartStart>()

  fun known(songId: String): BestPartStart? = starts[songId]

  suspend fun startMsFor(
    context: Context,
    database: MusicDatabase,
    songId: String,
    durationMs: Long,
    isLocal: Boolean = false,
  ): Long? {
    starts[songId]?.let { cached ->
      return cached.startMs.takeIf { cached.source != BestPartStart.Source.FALLBACK }
    }
    ensureLoaded(context)

    val heat = if (!isLocal && isYouTubeId(songId)) heatmapFor(songId) else null
    val effectiveDurationMs = durationMs.takeIf { it > 0 } ?: heat?.durationMs ?: 0L
    val lines = syncedLines(database, songId)
    val result = BestPart.pick(heat, lines, effectiveDurationMs)
    if (result.source != BestPartStart.Source.FALLBACK) {
      starts[songId] = result
      return result.startMs
    }
    return null
  }

  private suspend fun heatmapFor(videoId: String): Heatmap? {
    val now = System.currentTimeMillis()
    stored[videoId]?.let { kept ->
      val heat = kept.heatmap()
      val fresh = now - kept.fetchedAt < if (heat != null) MONTH_MS else WEEK_MS
      if (fresh) return heat
    }
    val answer =
      withTimeoutOrNull(HEATMAP_TIMEOUT_MS) {
        withContext(Dispatchers.IO) {
          try {
            val payload =
              buildJsonObject {
                  putJsonObject("context") {
                    putJsonObject("client") {
                      put("clientName", "WEB")
                      put("clientVersion", WEB_CLIENT_VERSION)
                      put("hl", "en")
                      put("gl", "US")
                    }
                  }
                  put("videoId", videoId)
                }
                .toString()

            val request =
              Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/next?prettyPrint=false")
                .header("User-Agent", WEB_USER_AGENT)
                .header("Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com/")
                .header("X-YouTube-Client-Name", "1")
                .header("X-YouTube-Client-Version", WEB_CLIENT_VERSION)
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).execute().use { response ->
              if (!response.isSuccessful) return@withContext null
              val body = response.body?.string() ?: return@withContext null
              json.parseToJsonElement(body) as? JsonObject
            }
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Timber.d(e, "No heatmap answer for %s", videoId)
            null
          }
        }
      } ?: return stored[videoId]?.heatmap()

    val heat = BestPart.parseHeatmap(answer)
    stored[videoId] = StoredHeat(heat?.segmentMs ?: 0L, heat?.intensity.orEmpty(), now)
    save()
    return heat
  }

  private suspend fun syncedLines(
    database: MusicDatabase,
    songId: String,
  ): List<BestPartLyricLine> =
    withContext(Dispatchers.IO) {
      try {
        val rawLyrics = database.lyrics(songId).firstOrNull()?.lyrics
        BestPart.parseLrcLines(rawLyrics)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Timber.d(e, "No synced lyrics for %s", songId)
        emptyList()
      }
    }

  fun isYouTubeId(id: String): Boolean = YOUTUBE_ID.matches(id)

  private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")

  private suspend fun ensureLoaded(context: Context) =
    lock.withLock {
      if (cacheFile != null) return@withLock
      val target = File(context.applicationContext.filesDir, FILE_NAME)
      cacheFile = target
      withContext(Dispatchers.IO) {
        if (!target.exists()) return@withContext
        runCatching { json.decodeFromString(Stored.serializer(), target.readText()) }
          .onSuccess { kept -> stored.putAll(kept.heats) }
          .onFailure {
            Timber.w(it, "Discarding unreadable best part heatmap cache")
            target.delete()
          }
      }
    }

  private suspend fun save() =
    lock.withLock {
      val target = cacheFile ?: return@withLock
      withContext(Dispatchers.IO) {
        runCatching {
            val kept =
              stored.entries
                .sortedByDescending { it.value.fetchedAt }
                .take(MAX_KEPT)
                .associate { it.key to it.value }
            target.writeText(json.encodeToString(Stored.serializer(), Stored(heats = kept)))
          }
          .onFailure { Timber.w(it, "Could not write best part heatmap cache") }
      }
    }

  @Serializable
  private data class Stored(val version: Int = 1, val heats: Map<String, StoredHeat> = emptyMap())

  @Serializable
  private data class StoredHeat(
    val segmentMs: Long,
    val intensity: List<Float>,
    val fetchedAt: Long,
  ) {
    fun heatmap(): Heatmap? =
      if (segmentMs > 0 && intensity.isNotEmpty()) Heatmap(segmentMs, intensity) else null
  }

  private const val FILE_NAME = "best_part_heatmaps.json"
  private const val MAX_KEPT = 500
  private const val HEATMAP_TIMEOUT_MS = 8_000L
  private const val MONTH_MS = 30L * 24 * 3600 * 1000
  private const val WEEK_MS = 7L * 24 * 3600 * 1000
  private const val WEB_CLIENT_VERSION = "2.20250101.00.00"
  private const val WEB_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
}
