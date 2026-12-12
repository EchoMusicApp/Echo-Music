package echo.music.iad1tya.data.sources.extra

import android.util.Base64
import android.util.Log
import com.music.echo.extensions.AddonStreamResponse
import com.music.echo.extensions.AddonTrack
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

data class ExtraStreamResult(
  val url: String,
  val sourceName: String,
  val qualityLabel: String,
  val codec: String,
)

/**
 * Built-in extra audio sources adapted from Mochy Music's JioSaavn and Monochrome modules.
 * Uses Echo's OkHttp + kotlinx.serialization stack with no external account required.
 */
object ExtraAudioSources {
  private val json = Json { ignoreUnknownKeys = true }

  private val httpClient =
    OkHttpClient.Builder()
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .build()

  private const val SAAVN_API = "https://www.jiosaavn.com/api.php"
  private const val SAAVN_MEDIA_KEY = "38346591"
  private const val MONOCHROME_SERVER = "https://tracks.monochrome.st"
  private const val TAG = "ExtraAudioSources"

  /** How long Monochrome is left alone after its server refused to serve a song. */
  private const val MONOCHROME_REFUSED_PAUSE_MS = 30 * 60_000L

  /**
   * Until when Monochrome is skipped. Its search can answer while its song files are refused (they
   * now ask for a session, HTTP 401): every song then waited for two requests that could not work
   * before it played from another source.
   */
  @Volatile private var monochromeRefusedUntilMs = 0L

  private const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

  suspend fun testJioSaavn(): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val url =
          "$SAAVN_API?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=android&p=1&n=1&q=test"
        val req =
          Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .header("Cookie", "explicit_content=1")
            .build()
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) error("HTTP ${resp.code}")
          "JioSaavn reachable (AAC up to 320 kbps)"
        }
      }
    }

  suspend fun testMonochrome(): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val url = "$MONOCHROME_SERVER/search/tracks?q=test&limit=5"
        val req =
          Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        val body =
          httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
          }
        // The search alone says nothing about playback: ask for a song too.
        val trackId =
          monochromeTracks(body).firstOrNull()?.id ?: error("the search returned no songs")
        val code = probeMonochromeTrack(trackId)
        if (code !in 200..299) error(monochromeProblem(code))
        "Monochrome reachable (Lossless FLAC)"
      }
    }

  suspend fun resolveAsAddonStream(
    title: String?,
    artist: String?,
    enableMonochrome: Boolean,
    enableJioSaavn: Boolean,
    query: String? = null,
    pick: ((List<AddonTrack>) -> AddonTrack?)? = null,
  ): AddonStreamResponse? {
    val result =
      resolveStream(
        title = title.orEmpty(),
        artist = artist.orEmpty(),
        enableMonochrome = enableMonochrome,
        enableJioSaavn = enableJioSaavn,
        query = query,
        pick = pick,
      ) ?: return null
    val isFlac = result.codec.equals("FLAC", ignoreCase = true)
    return AddonStreamResponse(
      url = result.url,
      format = if (isFlac) "flac" else "aac",
      quality = result.qualityLabel,
      streamQuality = result.qualityLabel,
      audioQuality = if (isFlac) "LOSSLESS" else "HIGH",
      codec = result.codec,
    )
  }

  /**
   * [pick] chooses the song among the search results, as addon matches are chosen: the first
   * result is often another song (a live take, a remix, a namesake by another artist), and that
   * song then played in place of the one asked for. Without [pick] the first result is kept.
   */
  suspend fun resolveStream(
    title: String,
    artist: String,
    enableMonochrome: Boolean,
    enableJioSaavn: Boolean,
    query: String? = null,
    pick: ((List<AddonTrack>) -> AddonTrack?)? = null,
  ): ExtraStreamResult? =
    withContext(Dispatchers.IO) {
      val search =
        query?.takeIf { it.isNotBlank() }
          ?: listOf(title.trim(), artist.trim()).filter { it.isNotEmpty() }.joinToString(" ")
      if (search.isBlank()) return@withContext null
      val choose: (List<AddonTrack>) -> AddonTrack? = pick ?: { it.firstOrNull() }

      if (enableMonochrome) {
        resolveMonochrome(search, choose)?.let { return@withContext it }
      }
      if (enableJioSaavn) {
        resolveJioSaavn(search, choose)?.let { return@withContext it }
      }
      null
    }

  /** The playable songs in a Monochrome search answer. */
  internal fun monochromeTracks(body: String): List<AddonTrack> {
    val root = json.parseToJsonElement(body) as? JsonObject
    return (root?.get("tracks") as? JsonArray).orEmpty().mapNotNull { element ->
      val obj = element as? JsonObject ?: return@mapNotNull null
      if ((obj["playable"] as? JsonPrimitive)?.booleanOrNull == false) return@mapNotNull null
      val id =
        (obj["trackId"] as? JsonPrimitive)?.contentOrNull
          ?: (obj["id"] as? JsonPrimitive)?.contentOrNull
          ?: return@mapNotNull null
      AddonTrack(
        id = id,
        title = (obj["title"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
        artist =
          (obj["artistNames"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            ?.joinToString(", ")
            .orEmpty(),
        // Milliseconds here, seconds in a track.
        duration = (obj["duration"] as? JsonPrimitive)?.longOrNull?.let { (it / 1000L).toInt() },
      )
    }
  }

  /**
   * Asks for the first bytes of a song and returns the HTTP status. A refusal (401) is about
   * the server, not the song, so Monochrome is paused; a song it serves ends the pause.
   */
  private fun probeMonochromeTrack(trackId: String): Int {
    val req =
      Request.Builder()
        .url("$MONOCHROME_SERVER/track/$trackId")
        .header("User-Agent", USER_AGENT)
        .header("Range", "bytes=0-41")
        .build()
    val code = httpClient.newCall(req).execute().use { it.code }
    if (isRefusal(code)) {
      monochromeRefusedUntilMs = System.currentTimeMillis() + MONOCHROME_REFUSED_PAUSE_MS
    } else if (code in 200..299) {
      monochromeRefusedUntilMs = 0L
    }
    return code
  }

  internal fun isRefusal(code: Int): Boolean = code == 401

  internal fun monochromeProblem(code: Int): String =
    if (isRefusal(code)) "search works, but the server refuses to play songs (HTTP $code)"
    else "songs unavailable (HTTP $code)"

  private fun resolveMonochrome(
    query: String,
    choose: (List<AddonTrack>) -> AddonTrack?,
  ): ExtraStreamResult? =
    runCatching {
      if (System.currentTimeMillis() < monochromeRefusedUntilMs) return@runCatching null
      val url = "$MONOCHROME_SERVER/search/tracks?q=${encode(query)}&limit=5"
      val req =
        Request.Builder()
          .url(url)
          .header("Accept", "application/json")
          .header("User-Agent", USER_AGENT)
          .build()
      val body =
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) return@runCatching null
          resp.body?.string()
        } ?: return@runCatching null

      val candidates = monochromeTracks(body)
      val first = choose(candidates)?.id ?: return@runCatching null

      val streamUrl = "$MONOCHROME_SERVER/track/$first"
      val code = probeMonochromeTrack(first)
      if (code !in 200..299) {
        Log.w(TAG, "Monochrome did not serve track $first: ${monochromeProblem(code)}")
        return@runCatching null
      }

      ExtraStreamResult(
        url = streamUrl,
        sourceName = "Monochrome",
        qualityLabel = "FLAC Lossless",
        codec = "FLAC",
      )
    }.getOrNull()

  private fun resolveJioSaavn(
    query: String,
    choose: (List<AddonTrack>) -> AddonTrack?,
  ): ExtraStreamResult? =
    runCatching {
      val url =
        "$SAAVN_API?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=android&p=1&n=5&q=${encode(query)}"
      val req =
        Request.Builder()
          .url(url)
          .header("Accept", "application/json")
          .header("User-Agent", USER_AGENT)
          .header("Cookie", "explicit_content=1")
          .build()
      val body =
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) return@runCatching null
          resp.body?.string()
        } ?: return@runCatching null

      val root = json.parseToJsonElement(body) as? JsonObject ?: return@runCatching null
      val results = root["results"] as? JsonArray ?: return@runCatching null
      val songs =
        results.mapNotNull { el ->
          val song = el as? JsonObject ?: return@mapNotNull null
          val more = song["more_info"] as? JsonObject ?: return@mapNotNull null
          (more["encrypted_media_url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: return@mapNotNull null
          song to more
        }
      val candidates =
        songs.mapIndexed { index, (song, more) ->
          val artistMap = more["artistMap"] as? JsonObject
          val names =
            listOf("primary_artists", "featured_artists").flatMap { key ->
              (artistMap?.get(key) as? JsonArray).orEmpty().mapNotNull {
                ((it as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull
              }
            }
          AddonTrack(
            id = index.toString(),
            title = unescapeHtml((song["title"] as? JsonPrimitive)?.contentOrNull.orEmpty()),
            artist =
              unescapeHtml(
                names.joinToString(", ").ifBlank {
                  (song["subtitle"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                }
              ),
            duration =
              (more["duration"] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() },
          )
        }
      val chosen = choose(candidates)?.id?.toIntOrNull() ?: return@runCatching null
      val more = songs[chosen].second
      val encrypted = (more["encrypted_media_url"] as JsonPrimitive).content
      val decrypted = decryptSaavnUrl(encrypted) ?: return@runCatching null
      val has320 =
        (more["320kbps"] as? JsonPrimitive)?.contentOrNull.equals("true", ignoreCase = true)
      val bestUrl = if (has320) upgradeSaavnBitrate(decrypted, 320) else decrypted
      ExtraStreamResult(
        url = bestUrl,
        sourceName = "JioSaavn",
        qualityLabel = if (has320) "AAC 320" else "AAC 160",
        codec = "AAC",
      )
    }.getOrNull()

  private fun decryptSaavnUrl(encrypted: String): String? =
    runCatching {
      val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
      cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(SAAVN_MEDIA_KEY.toByteArray(), "DES"))
      val rawBytes = Base64.decode(encrypted.trim(), Base64.DEFAULT)
      String(cipher.doFinal(rawBytes), Charsets.UTF_8).trim()
    }.getOrNull()?.takeIf { it.startsWith("http") }

  private fun upgradeSaavnBitrate(url: String, kbps: Int): String {
    val pattern = Regex("_(12|48|96|160|320)\\.(mp4|m4a|aac|mp3)(?=[?#]|$)", RegexOption.IGNORE_CASE)
    val match = pattern.find(url) ?: return url
    val candidate = url.replaceRange(match.range, "_$kbps.${match.groupValues[2]}")
    val req =
      Request.Builder()
        .url(candidate)
        .header("User-Agent", USER_AGENT)
        .header("Range", "bytes=0-1")
        .build()
    val ok = runCatching { httpClient.newCall(req).execute().use { it.isSuccessful } }.getOrDefault(false)
    return if (ok) candidate else url
  }

  /** JioSaavn titles come HTML-escaped ("Don&#039;t", "&amp;"). */
  private fun unescapeHtml(text: String): String =
    text
      .replace("&quot;", "\"")
      .replace("&#039;", "'")
      .replace("&#39;", "'")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&amp;", "&")

  private fun encode(text: String): String =
    URLEncoder.encode(text, "UTF-8").replace("+", "%20")
}
