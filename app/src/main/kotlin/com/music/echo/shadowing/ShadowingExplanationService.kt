package echo.music.iad1tya.shadowing

import android.content.Context
import echo.music.iad1tya.api.KiloPreset
import echo.music.iad1tya.lyrics.shadowing.ExplanationLevel
import echo.music.iad1tya.lyrics.shadowing.PhraseExplanation
import echo.music.iad1tya.lyrics.shadowing.SentenceExplanation
import echo.music.iad1tya.lyrics.shadowing.ShadowingSentence
import echo.music.iad1tya.utils.Wikipedia
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

data class AiExplanationConfig(
  val aiProvider: String = KiloPreset.NAME,
  val baseUrl: String = KiloPreset.CHAT_COMPLETIONS_URL,
  val apiKey: String = "",
  val model: String = KiloPreset.DEFAULT_MODEL,
  val level: ExplanationLevel = ExplanationLevel.SIMPLE,
  val useEchoAiSettings: Boolean = true,
)

/**
 * Feature 2 engine: generates grounded, per-sentence English tutor explanations in small fast
 * batches (starting with the sentence currently on screen) so:
 * - First results appear in a few seconds instead of stalling on the whole song.
 * - Free AI models never run out of output tokens mid-JSON.
 * - Partial or slightly malformed JSON still recovers every completed sentence object cleanly.
 * - Users only ever see friendly plain-English messages instead of raw JSONException dumps.
 *
 * Uses Echo Music's existing [Wikipedia.fetchSongStory] (4s timeout) for real backstory grounding
 * and caches results on disk under `filesDir/shadowing_explanations/` for offline reuse.
 */
object ShadowingExplanationService {

  private const val BATCH_SIZE = 6

  private val httpClient =
    HttpClient(OkHttp) {
      install(HttpTimeout) {
        connectTimeoutMillis = 15_000
        requestTimeoutMillis = 45_000
        socketTimeoutMillis = 40_000
      }
    }

  suspend fun explainSongInBatches(
    context: Context,
    songId: String,
    title: String,
    artist: String?,
    album: String?,
    sentences: List<ShadowingSentence>,
    prioritySentenceIndex: Int,
    config: AiExplanationConfig,
    forceRefresh: Boolean = false,
    onBatchReady: (Map<Int, SentenceExplanation>) -> Unit,
  ): Result<Map<Int, SentenceExplanation>> =
    withContext(Dispatchers.IO) {
      try {
        if (sentences.isEmpty()) {
          return@withContext Result.failure(
            IllegalStateException("Play a song with English synced lyrics first."),
          )
        }

        val cacheFile = cacheFileFor(context, songId, sentences, config.level)
        if (!forceRefresh && cacheFile.exists()) {
          val cached = parseExplanationObjectsSafely(cacheFile.readText())
          if (cached.isNotEmpty()) {
            onBatchReady(cached)
            if (cached.size >= sentences.size) {
              return@withContext Result.success(cached)
            }
          }
        }

        // Quick 4-second Wikipedia backstory fetch so cultural references stay grounded without lagging
        val backstory =
          withTimeoutOrNull(4_000L) {
            runCatching {
              Wikipedia.fetchSongStory(title, artist, album)?.extract?.take(700)
            }.getOrNull()
          }

        val (finalUrl, finalModel, finalKey, isAnthropic) = resolveEndpoint(config)

        // Order batches starting around the user's current sentence so it appears right away!
        val safeStart = prioritySentenceIndex.coerceIn(0, sentences.lastIndex)
        val reordered =
          sentences.drop(safeStart) + sentences.take(safeStart)
        val batches = reordered.chunked(BATCH_SIZE)

        val accumulated = linkedMapOf<Int, SentenceExplanation>()
        if (!forceRefresh && cacheFile.exists()) {
          accumulated.putAll(parseExplanationObjectsSafely(cacheFile.readText()))
        }

        var lastBatchError: Exception? = null
        var succeededBatches = 0

        for (batch in batches) {
          val missing = if (forceRefresh) batch else batch.filter { it.id !in accumulated }
          if (missing.isEmpty()) continue

          try {
            val batchResult =
              fetchBatch(
                url = finalUrl,
                model = finalModel,
                apiKey = finalKey,
                isAnthropic = isAnthropic,
                title = title,
                artist = artist,
                album = album,
                backstory = backstory,
                batch = missing,
                level = config.level,
              )
            if (batchResult.isNotEmpty()) {
              accumulated.putAll(batchResult)
              succeededBatches++
              saveCache(cacheFile, accumulated)
              withContext(Dispatchers.Main) { onBatchReady(batchResult) }
            } else {
              lastBatchError = IllegalStateException("empty_parse")
            }
          } catch (err: Exception) {
            lastBatchError = err
            // If we already got at least one batch successfully, keep serving what we have and stop on rate-limit
            val msg = err.message.orEmpty()
            if (msg.contains("401") || msg.contains("403") || msg.contains("429")) {
              break
            }
          }
        }

        if (accumulated.isNotEmpty()) {
          Result.success(accumulated)
        } else {
          Result.failure(Exception(friendlyErrorMessage(lastBatchError)))
        }
      } catch (err: Exception) {
        Result.failure(Exception(friendlyErrorMessage(err)))
      }
    }

  private data class EndpointConfig(
    val url: String,
    val model: String,
    val apiKey: String,
    val isAnthropic: Boolean,
  )

  private fun resolveEndpoint(config: AiExplanationConfig): EndpointConfig {
    val effectiveUrl =
      if (config.useEchoAiSettings && config.baseUrl.isNotBlank() && config.aiProvider != "DeepL") {
        config.baseUrl.trim()
      } else {
        KiloPreset.CHAT_COMPLETIONS_URL
      }
    val effectiveModel =
      if (config.useEchoAiSettings && config.model.isNotBlank() && config.aiProvider != "DeepL") {
        config.model.trim()
      } else {
        KiloPreset.DEFAULT_MODEL
      }
    val effectiveKey =
      if (config.useEchoAiSettings && config.aiProvider != "DeepL") config.apiKey.trim() else ""

    val useFallbackKilo =
      effectiveKey.isBlank() &&
        effectiveUrl != KiloPreset.CHAT_COMPLETIONS_URL &&
        !effectiveUrl.contains("localhost") &&
        !effectiveUrl.contains("127.0.0.1")

    val finalUrl = if (useFallbackKilo) KiloPreset.CHAT_COMPLETIONS_URL else effectiveUrl
    val finalModel = if (useFallbackKilo) KiloPreset.DEFAULT_MODEL else effectiveModel
    val finalKey = if (useFallbackKilo) "" else effectiveKey
    val isAnthropic =
      finalUrl.contains("api.anthropic.com", ignoreCase = true) &&
        finalUrl.contains("/messages", ignoreCase = true)

    return EndpointConfig(finalUrl, finalModel, finalKey, isAnthropic)
  }

  private suspend fun fetchBatch(
    url: String,
    model: String,
    apiKey: String,
    isAnthropic: Boolean,
    title: String,
    artist: String?,
    album: String?,
    backstory: String?,
    batch: List<ShadowingSentence>,
    level: ExplanationLevel,
  ): Map<Int, SentenceExplanation> {
    val systemPrompt =
      """
      You are a friendly English tutor explaining English song lyrics for non-native learners.
      ${level.promptGuidance}

      Return ONLY a valid JSON array with no extra text or markdown fences.
      Each object MUST match this schema:
      {"id":0,"standardEnglish":"plain English line","meaning":"short simple meaning (under 20 words)","references":[{"phrase":"exact phrase","explanation":"short meaning"}],"listeningTip":"brief connected-speech tip"}

      Rules:
      - Explain every sentence ID below, keeping answers short and crisp.
      - Use simple ASCII double quotes only.
      - If a line has no idiom/cultural reference, use "references":[].
      """.trimIndent()

    val userPrompt =
      buildString {
        appendLine("Song: $title")
        if (!artist.isNullOrBlank()) appendLine("Artist: $artist")
        if (!album.isNullOrBlank()) appendLine("Album: $album")
        if (!backstory.isNullOrBlank()) {
          appendLine("Context: $backstory")
        }
        appendLine("Lines:")
        batch.forEach { s -> appendLine("[${s.id}] ${s.sungText}") }
      }

    val requestJson =
      JSONObject().apply {
        if (model.isNotBlank()) put("model", model)
        if (isAnthropic) {
          put("system", systemPrompt)
          put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", userPrompt)))
        } else {
          put(
            "messages",
            JSONArray()
              .put(JSONObject().put("role", "system").put("content", systemPrompt))
              .put(JSONObject().put("role", "user").put("content", userPrompt)),
          )
        }
        put("temperature", 0.25)
        put("max_tokens", 1800)
      }

    val response =
      httpClient.post(url) {
        if (apiKey.isNotBlank()) {
          if (isAnthropic) header("x-api-key", apiKey)
          else header("Authorization", "Bearer $apiKey")
        }
        if (isAnthropic) {
          header("anthropic-version", "2023-06-01")
        } else {
          header("HTTP-Referer", "https://github.com/EchoMusicApp/Echo-Music")
          header("X-Title", "EchoMusic-Shadowing")
        }
        contentType(ContentType.Application.Json)
        setBody(requestJson.toString())
      }

    val bodyText = response.bodyAsText()
    if (!response.status.isSuccess()) {
      throw IllegalStateException("HTTP ${response.status.value}")
    }

    val assistantText = extractAssistantContent(bodyText) ?: throw IllegalStateException("empty_response")
    return parseExplanationObjectsSafely(assistantText)
  }

  private fun extractAssistantContent(responseBody: String): String? {
    val json = runCatching { JSONObject(responseBody) }.getOrNull() ?: return null
    json.optJSONArray("content")?.let { parts ->
      val text =
        (0 until parts.length())
          .mapNotNull { parts.optJSONObject(it)?.optString("text") }
          .joinToString("")
          .trim()
      if (text.isNotBlank()) return text
    }
    return json
      .optJSONArray("choices")
      ?.optJSONObject(0)
      ?.optJSONObject("message")
      ?.optString("content")
      ?.trim()
  }

  /**
   * Truncation-proof JSON parser:
   * 1. First tries standard JSONArray parsing after stripping fences & smart quotes.
   * 2. If the AI cut off mid-response (e.g. "Unterminated object at character 3776"), scans each
   *    balanced `{ ... }` top-level object and saves every valid completed explanation instead of
   *    failing the entire song!
   */
  internal fun parseExplanationObjectsSafely(rawContent: String): Map<Int, SentenceExplanation> {
    val cleaned =
      rawContent
        .trim()
        .replace(Regex("""^```(?:json)?\s*""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*```$"""), "")
        .replace('“', '"')
        .replace('”', '"')
        .trim()

    // Fast path: valid full JSON array
    val startIdx = cleaned.indexOf('[')
    val endIdx = cleaned.lastIndexOf(']')
    if (startIdx >= 0 && endIdx > startIdx) {
      val candidate =
        cleaned.substring(startIdx, endIdx + 1)
          .replace(Regex(""",\s*([}\]])"""), "$1")
      val arrayParsed = runCatching { parseJsonArray(JSONArray(candidate)) }.getOrNull()
      if (!arrayParsed.isNullOrEmpty()) return arrayParsed
    }

    // Recovery path: extract every complete balanced `{ ... }` top-level item even if truncated later
    val recovered = linkedMapOf<Int, SentenceExplanation>()
    var depth = 0
    var inString = false
    var escape = false
    var objStart = -1

    for (i in cleaned.indices) {
      val ch = cleaned[i]
      if (escape) {
        escape = false
        continue
      }
      if (ch == '\\' && inString) {
        escape = true
        continue
      }
      if (ch == '"') {
        inString = !inString
        continue
      }
      if (inString) continue

      if (ch == '{') {
        if (depth == 0) objStart = i
        depth++
      } else if (ch == '}') {
        if (depth > 0) {
          depth--
          if (depth == 0 && objStart >= 0) {
            val snippet =
              cleaned.substring(objStart, i + 1)
                .replace(Regex(""",\s*([}\]])"""), "$1")
            runCatching { parseSingleObject(JSONObject(snippet), recovered.size) }
              .getOrNull()
              ?.let { (id, exp) -> recovered[id] = exp }
            objStart = -1
          }
        }
      }
    }
    return recovered
  }

  private fun parseJsonArray(array: JSONArray): Map<Int, SentenceExplanation> {
    val map = linkedMapOf<Int, SentenceExplanation>()
    for (i in 0 until array.length()) {
      val obj = array.optJSONObject(i) ?: continue
      parseSingleObject(obj, i)?.let { (id, exp) -> map[id] = exp }
    }
    return map
  }

  private fun parseSingleObject(obj: JSONObject, fallbackId: Int): Pair<Int, SentenceExplanation>? {
    val meaning = obj.optString("meaning").trim()
    if (meaning.isEmpty()) return null
    val id = obj.optInt("id", fallbackId)
    val refs = mutableListOf<PhraseExplanation>()
    val refArr = obj.optJSONArray("references")
    if (refArr != null) {
      for (j in 0 until refArr.length()) {
        val ref = refArr.optJSONObject(j) ?: continue
        val phrase = ref.optString("phrase").trim()
        val exp = ref.optString("explanation").trim()
        if (phrase.isNotEmpty() && exp.isNotEmpty()) {
          refs.add(PhraseExplanation(phrase, exp))
        }
      }
    }
    return id to
      SentenceExplanation(
        standardEnglish = obj.optString("standardEnglish").trim().takeIf { it.isNotEmpty() },
        meaning = meaning,
        references = refs,
        listeningTip = obj.optString("listeningTip").trim().takeIf { it.isNotEmpty() },
      )
  }

  private fun friendlyErrorMessage(err: Exception?): String {
    val msg = err?.message.orEmpty()
    return when {
      msg.contains("401") || msg.contains("403") ->
        "Your AI API key isn't accepted. Please double-check Settings → AI Settings."
      msg.contains("429") ->
        "The free AI tutor is busy right now. Wait a few seconds and tap Explain again."
      msg.contains("500") || msg.contains("502") || msg.contains("503") ->
        "The AI service is temporarily down. Please try again in a moment."
      msg.contains("timeout", ignoreCase = true) ->
        "The explanation took too long. Tap Explain again to retry."
      msg.contains("Unable to resolve host", ignoreCase = true) ||
        msg.contains("UnknownHost", ignoreCase = true) ->
        "No internet connection. Previously explained songs still work offline."
      msg.contains("empty_parse") || msg.contains("empty_response") ->
        "The AI reply came back incomplete. Tap Explain again — or try Gemini in AI Settings for faster, cleaner results."
      else ->
        "Could not explain this song right now. Tap Explain to retry, or switch to another model in AI Settings."
    }
  }

  private fun saveCache(cacheFile: File, map: Map<Int, SentenceExplanation>) {
    val arr = JSONArray()
    for ((id, exp) in map) {
      val refs = JSONArray()
      for (r in exp.references) {
        refs.put(JSONObject().put("phrase", r.phrase).put("explanation", r.explanation))
      }
      arr.put(
        JSONObject()
          .put("id", id)
          .put("standardEnglish", exp.standardEnglish ?: "")
          .put("meaning", exp.meaning)
          .put("references", refs)
          .put("listeningTip", exp.listeningTip ?: ""),
      )
    }
    cacheFile.parentFile?.mkdirs()
    cacheFile.writeText(arr.toString())
  }

  private fun cacheFileFor(
    context: Context,
    songId: String,
    sentences: List<ShadowingSentence>,
    level: ExplanationLevel,
  ): File {
    val fingerprint = sha256("$songId|${level.name}|${sentences.size}|${sentences.first().sungText}")
    return File(File(context.applicationContext.filesDir, "shadowing_explanations"), "$fingerprint.json")
  }

  private fun sha256(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }.take(28)
  }

  fun cacheSizeBytes(context: Context): Long {
    val dir = File(context.applicationContext.filesDir, "shadowing_explanations")
    if (!dir.exists()) return 0L
    return dir.listFiles()?.sumOf { it.length() } ?: 0L
  }

  fun clearCache(context: Context) {
    val dir = File(context.applicationContext.filesDir, "shadowing_explanations")
    dir.listFiles()?.forEach { it.delete() }
  }
}
