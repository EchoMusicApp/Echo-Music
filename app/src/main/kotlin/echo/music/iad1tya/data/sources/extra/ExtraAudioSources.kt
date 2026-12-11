package echo.music.iad1tya.data.sources.extra

import android.util.Base64
import com.music.echo.extensions.AddonStreamResponse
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
        val url = "$MONOCHROME_SERVER/search/tracks?q=test&limit=1"
        val req =
          Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) error("HTTP ${resp.code}")
          "Monochrome reachable (Lossless FLAC)"
        }
      }
    }

  suspend fun resolveAsAddonStream(
    title: String?,
    artist: String?,
    enableMonochrome: Boolean,
    enableJioSaavn: Boolean,
  ): AddonStreamResponse? {
    val result =
      resolveStream(
        title = title.orEmpty(),
        artist = artist.orEmpty(),
        enableMonochrome = enableMonochrome,
        enableJioSaavn = enableJioSaavn,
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

  suspend fun resolveStream(
    title: String,
    artist: String,
    enableMonochrome: Boolean,
    enableJioSaavn: Boolean,
  ): ExtraStreamResult? =
    withContext(Dispatchers.IO) {
      if (title.isBlank() && artist.isBlank()) return@withContext null

      if (enableMonochrome) {
        resolveMonochrome(title, artist)?.let { return@withContext it }
      }
      if (enableJioSaavn) {
        resolveJioSaavn(title, artist)?.let { return@withContext it }
      }
      null
    }

  private fun resolveMonochrome(title: String, artist: String): ExtraStreamResult? =
    runCatching {
      val url = "$MONOCHROME_SERVER/search/tracks?q=${encode(buildQuery(title, artist))}&limit=10"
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

      val root = json.parseToJsonElement(body) as? JsonObject ?: return@runCatching null
      val tracks = root["tracks"] as? JsonArray ?: return@runCatching null
      val candidates =
        tracks.mapNotNull { element ->
          val obj = element as? JsonObject ?: return@mapNotNull null
          if ((obj["playable"] as? JsonPrimitive)?.booleanOrNull == false) {
            return@mapNotNull null
          }
          val trackId =
            (obj["trackId"] as? JsonPrimitive)?.contentOrNull
              ?: (obj["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
          val trackTitle = (obj["title"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
          val trackArtists =
            (obj["artistNames"] as? JsonArray)
              ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
              .orEmpty()
          ExtraSourceMatcher.Candidate(trackTitle, trackArtists, value = trackId)
        }
      val match = ExtraSourceMatcher.pick(title, artist, candidates) ?: return@runCatching null

      val streamUrl = "$MONOCHROME_SERVER/track/$match"
      val headReq =
        Request.Builder()
          .url(streamUrl)
          .header("User-Agent", USER_AGENT)
          .header("Range", "bytes=0-41")
          .build()
      val ok = httpClient.newCall(headReq).execute().use { it.isSuccessful }
      if (!ok) return@runCatching null

      ExtraStreamResult(
        url = streamUrl,
        sourceName = "Monochrome",
        qualityLabel = "FLAC Lossless",
        codec = "FLAC",
      )
    }.getOrNull()

  private data class SaavnCandidate(val decryptedUrl: String, val has320: Boolean)

  private fun resolveJioSaavn(title: String, artist: String): ExtraStreamResult? =
    runCatching {
      val url =
        "$SAAVN_API?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=android&p=1&n=10&q=${encode(buildQuery(title, artist))}"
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
      val candidates =
        results.mapNotNull { element ->
          val song = element as? JsonObject ?: return@mapNotNull null
          val more = song["more_info"] as? JsonObject ?: return@mapNotNull null
          val encrypted =
            (more["encrypted_media_url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
              ?: return@mapNotNull null
          val decrypted = decryptSaavnUrl(encrypted) ?: return@mapNotNull null
          val name = (song["title"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null

          val artistMap = more["artistMap"] as? JsonObject
          val artistEntries = { key: String -> (artistMap?.get(key) as? JsonArray).orEmpty() }
          val artists =
            (artistEntries("primary_artists") + artistEntries("featured_artists")).mapNotNull {
              ((it as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull
            }

          val language = (song["language"] as? JsonPrimitive)?.contentOrNull.orEmpty()
          val album = (more["album"] as? JsonPrimitive)?.contentOrNull.orEmpty()
          val variantWords =
            buildSet {
              if (language.equals("instrumental", ignoreCase = true)) add("instrumental")
              if (album.contains("karaoke", ignoreCase = true)) add("karaoke")
              if (album.contains("instrumental", ignoreCase = true)) add("instrumental")
            }
          val has320 = (more["320kbps"] as? JsonPrimitive)?.contentOrNull.equals("true", true)
          ExtraSourceMatcher.Candidate(
            title = name,
            artists = artists,
            variantWords = variantWords,
            value = SaavnCandidate(decrypted, has320),
          )
        }
      val match = ExtraSourceMatcher.pick(title, artist, candidates) ?: return@runCatching null

      val bestUrl =
        if (match.has320) upgradeSaavnBitrate(match.decryptedUrl, 320) else match.decryptedUrl
      ExtraStreamResult(
        url = bestUrl,
        sourceName = "JioSaavn",
        qualityLabel = if (match.has320) "AAC 320" else "AAC 160",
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

  private fun buildQuery(title: String, artist: String): String =
    listOf(title.trim(), artist.trim()).filter { it.isNotEmpty() }.joinToString(" ")

  private fun encode(text: String): String =
    URLEncoder.encode(text, "UTF-8").replace("+", "%20")
}
