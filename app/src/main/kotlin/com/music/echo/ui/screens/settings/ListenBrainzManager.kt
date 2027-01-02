package echo.music.iad1tya.ui.screens.settings

import android.content.Context
import echo.music.iad1tya.BuildConfig
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import timber.log.Timber

object ListenBrainzManager {
  private val logTag = "ListenBrainzManager"
  private val started = AtomicBoolean(false)
  private var scope: CoroutineScope? = null
  private var job: Job? = null
  private var lifecycleObserver: Any? = null
  private val httpClient = OkHttpClient()

  private val _lastSubmitTime = MutableStateFlow<Long?>(null)
  val lastSubmitTimeFlow = _lastSubmitTime.asStateFlow()

  private fun extractArtistName(artist: Any): String {
    try {
      val getterNames = listOf("getName", "getArtistName", "name")
      for (methodName in getterNames) {
        try {
          val method = artist.javaClass.getMethod(methodName)
          val result = method.invoke(artist)
          if (result is String && result.isNotBlank()) {
            return result
          }
        } catch (e: Exception) {}
      }

      val fieldNames = listOf("name", "artistName")
      for (fieldName in fieldNames) {
        try {
          val field = artist.javaClass.getDeclaredField(fieldName)
          field.isAccessible = true
          val result = field.get(artist)
          if (result is String && result.isNotBlank()) {
            return result
          }
        } catch (e: Exception) {}
      }

      val str = artist.toString()
      val namePattern = Regex("""name\s*=\s*([^,)\]]+)""")
      val match = namePattern.find(str)
      if (match != null) {
        val extractedName = match.groupValues[1].trim()
        if (extractedName.isNotBlank()) {
          return extractedName
        }
      }

      return str
    } catch (e: Exception) {
      Timber.tag(logTag).w(e, "extractArtistName failed, using toString()")
      return artist.toString()
    }
  }

  data class TokenValidationResult(val valid: Boolean, val userName: String? = null, val error: String? = null)

  /**
   * Validates a ListenBrainz user token against `GET /1/validate-token` and returns the associated
   * username when valid.
   */
  suspend fun validateToken(token: String): TokenValidationResult {
    val cleanToken = token.trim()
    if (cleanToken.isBlank()) {
      return TokenValidationResult(valid = false, error = "Token cannot be empty")
    }
    return withContext(Dispatchers.IO) {
      try {
        val request =
          Request.Builder()
            .url("https://api.listenbrainz.org/1/validate-token")
            .get()
            .addHeader("Authorization", "Token $cleanToken")
            .addHeader("User-Agent", "EchoMusic/${BuildConfig.VERSION_NAME}")
            .build()
        httpClient.newCall(request).execute().use { resp ->
          val raw = resp.body?.string().orEmpty()
          if (!resp.isSuccessful) {
            return@use TokenValidationResult(
              valid = false,
              error = "HTTP ${resp.code}: could not validate token",
            )
          }
          val json = JSONObject(raw)
          val valid = json.optBoolean("valid", false)
          val userName = json.optString("user_name").takeIf { it.isNotBlank() }
          if (valid) {
            TokenValidationResult(valid = true, userName = userName)
          } else {
            TokenValidationResult(
              valid = false,
              error = json.optString("message").ifBlank { "Invalid ListenBrainz token" },
            )
          }
        }
      } catch (e: Exception) {
        Timber.tag(logTag).e(e, "validateToken failed")
        TokenValidationResult(valid = false, error = e.message ?: "Network error")
      }
    }
  }

  suspend fun submitPlayingNow(
    context: Context,
    token: String,
    title: String,
    artistNames: String,
    releaseName: String,
    durationMs: Long,
    positionMs: Long,
  ): Boolean {
    if (token.isBlank()) return false
    if (title.isBlank()) return false
    return withContext(Dispatchers.IO) {
      try {
        val releasePart =
          if (releaseName.isBlank()) "" else "\"release_name\":\"${escapeJson(releaseName)}\","
        val trackMetadata =
          "{\"track_metadata\":{\"artist_name\":\"${escapeJson(
                    artistNames,
                )}\",\"track_name\":\"${escapeJson(
                    title,
                )}\",${releasePart}\"additional_info\":{\"duration_ms\":$durationMs,\"position_ms\":$positionMs,\"submission_client\":\"Echo Music\",\"submission_client_version\":\"${BuildConfig.VERSION_NAME}\"}}}"
        val listensJson = "[$trackMetadata]"
        val bodyJson = "{\"listen_type\":\"playing_now\",\"payload\":$listensJson}"
        Timber.tag(logTag).d("submitPlayingNow JSON: %s", bodyJson)
        val mediaType = "application/json".toMediaType()
        val body = bodyJson.toRequestBody(mediaType)
        val request =
          Request.Builder()
            .url("https://api.listenbrainz.org/1/submit-listens")
            .post(body)
            .addHeader("Content-Type", "application/json")
            .addHeader("Authorization", "Token $token")
            .addHeader("User-Agent", "EchoMusic/${BuildConfig.VERSION_NAME}")
            .build()

        httpClient.newCall(request).execute().use { resp ->
          val success = resp.isSuccessful
          if (success) {
            _lastSubmitTime.value = System.currentTimeMillis()
            Timber.tag(logTag).d("playing_now submitted for %s", title)
          } else {
            val respBody =
              try {
                resp.body?.string() ?: ""
              } catch (e: Exception) {
                "<unable to read>"
              }
            Timber.tag(logTag).w("playing_now submit failed: %s - %s", resp.code, respBody)
          }
          success
        }
      } catch (ex: Exception) {
        Timber.tag(logTag).e(ex, "submitPlayingNow failed")
        false
      }
    }
  }

  suspend fun submitFinished(
    context: Context,
    token: String,
    title: String,
    artistNames: String,
    releaseName: String,
    durationMs: Long,
    startMs: Long,
    endMs: Long,
  ): Boolean {
    if (token.isBlank()) return false
    if (title.isBlank()) return false
    return withContext(Dispatchers.IO) {
      try {
        val releasePart =
          if (releaseName.isBlank()) "" else "\"release_name\":\"${escapeJson(releaseName)}\","
        var listenedAtStart = (startMs / 1000L)
        val MIN_LISTEN_TS = 1033430400L
        if (listenedAtStart < MIN_LISTEN_TS) {
          Timber.tag(logTag)
            .w(
              "listened_at %s looks too small, replacing with current epoch seconds",
              listenedAtStart,
            )
          listenedAtStart = System.currentTimeMillis() / 1000L
        }
        val trackMetadataSingle =
          "{\"listened_at\":$listenedAtStart,\"track_metadata\":{\"artist_name\":\"${escapeJson(
                    artistNames,
                )}\",\"track_name\":\"${escapeJson(
                    title,
                )}\",${releasePart}\"additional_info\":{\"duration_ms\":$durationMs,\"start_ms\":$startMs,\"end_ms\":$endMs,\"submission_client\":\"Echo Music\",\"submission_client_version\":\"${BuildConfig.VERSION_NAME}\"}}}"
        val listensJson = "[$trackMetadataSingle]"
        val bodyJson = "{\"listen_type\":\"single\",\"payload\":$listensJson}"
        Timber.tag(logTag).d("submitFinished JSON: %s", bodyJson)
        val mediaType = "application/json".toMediaType()
        val body = bodyJson.toRequestBody(mediaType)
        val request =
          Request.Builder()
            .url("https://api.listenbrainz.org/1/submit-listens")
            .post(body)
            .addHeader("Content-Type", "application/json")
            .addHeader("Authorization", "Token $token")
            .addHeader("User-Agent", "EchoMusic/${BuildConfig.VERSION_NAME}")
            .build()

        httpClient.newCall(request).execute().use { resp ->
          val success = resp.isSuccessful
          if (success) {
            _lastSubmitTime.value = System.currentTimeMillis()
            Timber.tag(logTag).d("finished listen submitted for %s", title)
          } else {
            val respBody =
              try {
                resp.body?.string() ?: ""
              } catch (e: Exception) {
                "<unable to read>"
              }
            Timber.tag(logTag).w("finished listen submit failed: %s - %s", resp.code, respBody)
          }
          success
        }
      } catch (ex: Exception) {
        Timber.tag(logTag).e(ex, "submitFinished failed")
        false
      }
    }
  }

  private fun escapeJson(s: String): String =
    s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")

  fun isRunning(): Boolean = started.get()
}
