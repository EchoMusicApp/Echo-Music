package echo.music.iad1tya.shadowing

import android.content.Context
import echo.music.iad1tya.api.KiloPreset
import com.music.innertube.YouTube
import echo.music.iad1tya.lyrics.shadowing.ExplanationLevel
import echo.music.iad1tya.lyrics.shadowing.PhraseExplanation
import echo.music.iad1tya.lyrics.shadowing.SentenceExplanation
import echo.music.iad1tya.lyrics.shadowing.ShadowingSentence
import echo.music.iad1tya.utils.Wikipedia
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
  val geniusToken: String = "",
)

data class DeepFetchResult(
  val explanations: Map<Int, SentenceExplanation>,
  val sourcesUsed: List<String>,
  val note: String? = null,
)

/**
 * Feature 2 engine with two isolated modes:
 *
 * 1. **Fast-lane default ([explainSongFast]):**
 *    - Skips repeated / vocalization / non-English flow-through lines (zero wasted tokens).
 *    - Immediately requests ONLY the active sentence + next sentence (`[current, current+1]`)
 *      WITHOUT waiting for Wikipedia so the first meaning arrives right as Step 1 finishes.
 *    - Fetches Wikipedia song backstory in parallel and streams the rest in small 5-line batches.
 *
 * 2. **Opt-in Deep Fetch ([deepFetchSong]):**
 *    - Runs ONLY when the user explicitly toggles/taps Deep Fetch for the current song.
 *    - Combines Wikipedia song story + artist bio, YouTube InnerTube description/credits, and
 *      official Genius API annotations (when a free Genius Client Access Token is configured —
 *      never scrapes or bypasses bot checks).
 *    - Stores separately under a `deep` cache key so failures never disturb normal shadowing.
 */
object ShadowingExplanationService {

  private const val FAST_LEAD_SIZE = 2
  private const val BACKGROUND_BATCH_SIZE = 5
  private const val DEEP_BATCH_SIZE = 6

  private val httpClient =
    HttpClient(OkHttp) {
      install(HttpTimeout) {
        connectTimeoutMillis = 12_000
        requestTimeoutMillis = 35_000
        socketTimeoutMillis = 30_000
      }
    }

  suspend fun explainSongFast(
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
        val practiceSentences = sentences.filter { !it.isPlayOnly }
        if (practiceSentences.isEmpty()) {
          return@withContext Result.failure(
            IllegalStateException("Play a song with English synced lyrics first."),
          )
        }

        val cacheFile = cacheFileFor(context, songId, sentences, config.level, deep = false)
        val deepCacheFile = cacheFileFor(context, songId, sentences, config.level, deep = true)
        val accumulated = linkedMapOf<Int, SentenceExplanation>()

        // Prefer already-fetched deep cache if present and not forcing refresh
        if (!forceRefresh && deepCacheFile.exists()) {
          val deepCached = parseExplanationObjectsSafely(deepCacheFile.readText())
          if (deepCached.isNotEmpty()) {
            accumulated.putAll(deepCached)
            withContext(Dispatchers.Main) { onBatchReady(deepCached) }
            if (practiceSentences.all { it.id in accumulated }) {
              return@withContext Result.success(accumulated)
            }
          }
        }
        if (!forceRefresh && cacheFile.exists()) {
          val cached = parseExplanationObjectsSafely(cacheFile.readText())
          if (cached.isNotEmpty()) {
            accumulated.putAll(cached)
            withContext(Dispatchers.Main) { onBatchReady(cached) }
            if (practiceSentences.all { it.id in accumulated }) {
              return@withContext Result.success(accumulated)
            }
          }
        }

        val endpoint = resolveEndpoint(config)

        // Reorder strictly from the user's current sentence forward (wrapping around)
        val safeAnchorId = sentences.getOrNull(prioritySentenceIndex.coerceIn(0, sentences.lastIndex))?.id ?: 0
        val startPos = practiceSentences.indexOfFirst { it.id >= safeAnchorId }.takeIf { it >= 0 } ?: 0
        val ordered = practiceSentences.drop(startPos) + practiceSentences.take(startPos)
        val missingAll = if (forceRefresh) ordered else ordered.filter { it.id !in accumulated }
        if (missingAll.isEmpty()) {
          return@withContext Result.success(accumulated)
        }

        // Launch Wikipedia lookup IN PARALLEL so the first 2-line fast-lane never waits for it!
        val leadChunk = missingAll.take(FAST_LEAD_SIZE)
        val remainingChunks = missingAll.drop(FAST_LEAD_SIZE).chunked(BACKGROUND_BATCH_SIZE)

        var lastBatchError: Exception? = null
        coroutineScope {
          val wikiDeferred =
            async {
              withTimeoutOrNull(3_500L) {
                runCatching { Wikipedia.fetchSongStory(title, artist, album)?.extract?.take(650) }
                  .getOrNull()
              }
            }

          // 1) Instant fast-lane for active + next sentence (NO waiting on Wikipedia!)
          try {
            val leadResult =
              fetchBatch(
                endpoint = endpoint,
                title = title,
                artist = artist,
                album = album,
                contextText = null,
                batch = leadChunk,
                level = config.level,
                deepMode = false,
              )
            if (leadResult.isNotEmpty()) {
              accumulated.putAll(leadResult)
              saveCache(cacheFile, accumulated)
              withContext(Dispatchers.Main) { onBatchReady(leadResult) }
            }
          } catch (err: Exception) {
            lastBatchError = err
          }

          val backstory = wikiDeferred.await()

          // 2) Background streaming batches for the rest of the song
          for (batch in remainingChunks) {
            val missing = if (forceRefresh) batch else batch.filter { it.id !in accumulated }
            if (missing.isEmpty()) continue
            try {
              val batchResult =
                fetchBatch(
                  endpoint = endpoint,
                  title = title,
                  artist = artist,
                  album = album,
                  contextText = backstory,
                  batch = missing,
                  level = config.level,
                  deepMode = false,
                )
              if (batchResult.isNotEmpty()) {
                accumulated.putAll(batchResult)
                saveCache(cacheFile, accumulated)
                withContext(Dispatchers.Main) { onBatchReady(batchResult) }
              } else {
                lastBatchError = IllegalStateException("empty_parse")
              }
            } catch (err: Exception) {
              lastBatchError = err
              val msg = err.message.orEmpty()
              if (msg.contains("401") || msg.contains("403") || msg.contains("429")) {
                break
              }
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

  /**
   * Opt-in comprehensive fetch gathering Wikipedia (song + artist), YouTube InnerTube description,
   * and official Genius API annotations (if the user added a free Genius Client Access Token).
   */
  suspend fun deepFetchSong(
    context: Context,
    songId: String,
    title: String,
    artist: String?,
    album: String?,
    sentences: List<ShadowingSentence>,
    prioritySentenceIndex: Int,
    config: AiExplanationConfig,
    onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    onBatchReady: (Map<Int, SentenceExplanation>) -> Unit,
  ): Result<DeepFetchResult> =
    withContext(Dispatchers.IO) {
      try {
        val practiceSentences = sentences.filter { !it.isPlayOnly }
        if (practiceSentences.isEmpty()) {
          return@withContext Result.failure(
            IllegalStateException("Play an English song with synced lyrics first."),
          )
        }

        val sourcesUsed = mutableListOf<String>()
        var geniusNote: String? = null

        val gatheredContext =
          coroutineScope {
            val wikiSongDeferred =
              async {
                withTimeoutOrNull(8_000L) {
                  runCatching { Wikipedia.fetchSongStory(title, artist, album)?.extract?.take(1_600) }
                    .getOrNull()
                }
              }
            val wikiArtistDeferred =
              async {
                if (artist.isNullOrBlank()) null
                else {
                  withTimeoutOrNull(6_000L) {
                    runCatching { Wikipedia.fetchArtistBio(artist)?.extract?.take(700) }.getOrNull()
                  }
                }
              }
            val ytDescDeferred =
              async {
                withTimeoutOrNull(6_000L) {
                  runCatching { YouTube.getMediaInfo(songId).getOrNull()?.description?.take(1_000) }
                    .getOrNull()
                }
              }
            val geniusDeferred =
              async {
                val token = config.geniusToken.trim()
                if (token.isBlank()) {
                  geniusNote = "Tip: add a free Genius API token in Settings → Shadowing Practice to include verified Genius annotations."
                  null
                } else {
                  withTimeoutOrNull(10_000L) {
                    fetchGeniusAnnotations(title, artist, token)
                  }
                }
              }

            val wikiSong = wikiSongDeferred.await()
            val wikiArtist = wikiArtistDeferred.await()
            val ytDesc = ytDescDeferred.await()
            val genius = geniusDeferred.await()

            buildString {
              if (!wikiSong.isNullOrBlank()) {
                sourcesUsed.add("Wikipedia")
                appendLine("WIKIPEDIA SONG STORY:\n$wikiSong")
              }
              if (!wikiArtist.isNullOrBlank()) {
                if ("Wikipedia" !in sourcesUsed) sourcesUsed.add("Wikipedia")
                appendLine("ARTIST BACKGROUND:\n$wikiArtist")
              }
              if (!ytDesc.isNullOrBlank()) {
                sourcesUsed.add("YouTube")
                appendLine("YOUTUBE DESCRIPTION/CREDITS:\n$ytDesc")
              }
              if (!genius.isNullOrBlank()) {
                sourcesUsed.add("Genius")
                appendLine("GENIUS ANNOTATIONS:\n$genius")
              }
            }.trim().takeIf { it.isNotBlank() }
          }

        val endpoint = resolveEndpoint(config)
        val safeAnchorId = sentences.getOrNull(prioritySentenceIndex.coerceIn(0, sentences.lastIndex))?.id ?: 0
        val startPos = practiceSentences.indexOfFirst { it.id >= safeAnchorId }.takeIf { it >= 0 } ?: 0
        val ordered = practiceSentences.drop(startPos) + practiceSentences.take(startPos)
        val batches = ordered.chunked(DEEP_BATCH_SIZE)

        val deepCacheFile = cacheFileFor(context, songId, sentences, config.level, deep = true)
        val accumulated = linkedMapOf<Int, SentenceExplanation>()
        var lastError: Exception? = null
        val totalCount = practiceSentences.size
        withContext(Dispatchers.Main) { onProgress(0, totalCount) }

        for (batch in batches) {
          try {
            val res =
              fetchBatch(
                endpoint = endpoint,
                title = title,
                artist = artist,
                album = album,
                contextText = gatheredContext,
                batch = batch,
                level = config.level,
                deepMode = true,
              )
            if (res.isNotEmpty()) {
              accumulated.putAll(res)
              saveCache(deepCacheFile, accumulated)
              val done = accumulated.size.coerceAtMost(totalCount)
              withContext(Dispatchers.Main) {
                onBatchReady(res)
                onProgress(done, totalCount)
              }
            }
          } catch (err: Exception) {
            lastError = err
            val msg = err.message.orEmpty()
            if (msg.contains("401") || msg.contains("403") || msg.contains("429")) break
          }
        }

        if (accumulated.isNotEmpty()) {
          Result.success(
            DeepFetchResult(
              explanations = accumulated,
              sourcesUsed = sourcesUsed.ifEmpty { listOf("AI") },
              note = geniusNote,
            ),
          )
        } else {
          Result.failure(Exception(friendlyErrorMessage(lastError)))
        }
      } catch (err: Exception) {
        Result.failure(Exception(friendlyErrorMessage(err)))
      }
    }

  private suspend fun fetchGeniusAnnotations(
    title: String,
    artist: String?,
    token: String,
  ): String? {
    val cleanQuery = listOfNotNull(title.trim().takeIf { it.isNotEmpty() }, artist?.trim()?.takeIf { it.isNotEmpty() }).joinToString(" ")
    if (cleanQuery.isBlank()) return null

    val searchRes =
      httpClient.get("https://api.genius.com/search") {
        header("Authorization", "Bearer $token")
        parameter("q", cleanQuery)
      }
    if (!searchRes.status.isSuccess()) return null

    val searchJson = runCatching { JSONObject(searchRes.bodyAsText()) }.getOrNull() ?: return null
    val hits = searchJson.optJSONObject("response")?.optJSONArray("hits") ?: return null
    val songId =
      (0 until minOf(hits.length(), 4))
        .asSequence()
        .mapNotNull { hits.optJSONObject(it)?.optJSONObject("result") }
        .firstOrNull { res ->
          val resTitle = res.optString("title")
          resTitle.contains(title.substringBefore("(").trim(), ignoreCase = true)
        }?.optInt("id", -1)
        ?.takeIf { it > 0 }
        ?: hits.optJSONObject(0)?.optJSONObject("result")?.optInt("id", -1)?.takeIf { it > 0 }
        ?: return null

    val refRes =
      httpClient.get("https://api.genius.com/referents") {
        header("Authorization", "Bearer $token")
        parameter("song_id", songId)
        parameter("text_format", "plain")
        parameter("per_page", 15)
      }
    if (!refRes.status.isSuccess()) return null

    val refJson = runCatching { JSONObject(refRes.bodyAsText()) }.getOrNull() ?: return null
    val referents = refJson.optJSONObject("response")?.optJSONArray("referents") ?: return null
    return buildString {
      for (i in 0 until referents.length()) {
        val ref = referents.optJSONObject(i) ?: continue
        val fragment = ref.optString("fragment").replace(Regex("""\s+"""), " ").trim()
        val body =
          ref.optJSONArray("annotations")
            ?.optJSONObject(0)
            ?.optJSONObject("body")
            ?.optString("plain")
            ?.replace(Regex("""\s+"""), " ")
            ?.trim()
            .orEmpty()
        if (fragment.isNotEmpty() && body.isNotEmpty()) {
          appendLine("\"$fragment\": ${body.take(260)}")
        }
        if (length > 1_800) break
      }
    }.trim().takeIf { it.isNotBlank() }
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
    endpoint: EndpointConfig,
    title: String,
    artist: String?,
    album: String?,
    contextText: String?,
    batch: List<ShadowingSentence>,
    level: ExplanationLevel,
    deepMode: Boolean,
  ): Map<Int, SentenceExplanation> {
    val depthNote =
      if (deepMode) "Use the verified song backstory, credits, and Genius annotations below to explain metaphors, slang, and references accurately."
      else "Keep explanations crisp and instant."

    val systemPrompt =
      """
      You are a friendly English tutor explaining English song lyrics for non-native learners.
      ${level.promptGuidance}
      $depthNote

      Return ONLY a valid JSON array with no extra text or markdown fences.
      Schema:
      {"id":0,"isEnglish":true,"standardEnglish":"exact lyric with contractions expanded ONLY","meaning":"one simple natural sentence explaining what the singer actually means","references":[{"phrase":"exact phrase","explanation":"short explanation"}],"listeningTip":"brief pronunciation or connected-speech tip"}

      STRICT RULES:
      - If a line is NOT English (e.g. Spanish, French, Hindi, chant like "Tsamina mina"), set "isEnglish":false and keep "meaning":"Non-English lyric".
      - "standardEnglish" MUST keep the singer's exact words and sentence structure; ONLY expand sung contractions like wanna->want to, gonna->going to, burnin'->burning, 'cause->because. DO NOT paraphrase! If already standard English, copy it unchanged.
      - "meaning" MUST explain the actual intent/emotion in one clear sentence (under 18 words) — never copy "standardEnglish".
      - Use simple ASCII double quotes only.
      - If no idiom/cultural reference exists, return "references":[].
      """.trimIndent()

    val userPrompt =
      buildString {
        appendLine("Song: $title")
        if (!artist.isNullOrBlank()) appendLine("Artist: $artist")
        if (!album.isNullOrBlank()) appendLine("Album: $album")
        if (!contextText.isNullOrBlank()) appendLine("Verified context:\n$contextText")
        appendLine("Lines:")
        batch.forEach { s -> appendLine("[${s.id}] ${s.sungText}") }
      }

    val maxTokens =
      when {
        deepMode -> 2_600
        batch.size <= 2 -> 500
        else -> 1_400
      }

    val requestJson =
      JSONObject().apply {
        if (endpoint.model.isNotBlank()) put("model", endpoint.model)
        if (endpoint.isAnthropic) {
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
        put("temperature", 0.2)
        put("max_tokens", maxTokens)
      }

    val response =
      httpClient.post(endpoint.url) {
        if (endpoint.apiKey.isNotBlank()) {
          if (endpoint.isAnthropic) header("x-api-key", endpoint.apiKey)
          else header("Authorization", "Bearer ${endpoint.apiKey}")
        }
        if (endpoint.isAnthropic) {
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

  internal fun parseExplanationObjectsSafely(rawContent: String): Map<Int, SentenceExplanation> {
    val cleaned =
      rawContent
        .trim()
        .replace(Regex("""^```(?:json)?\s*""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*```$"""), "")
        .replace('“', '"')
        .replace('”', '"')
        .trim()

    val startIdx = cleaned.indexOf('[')
    val endIdx = cleaned.lastIndexOf(']')
    if (startIdx >= 0 && endIdx > startIdx) {
      val candidate =
        cleaned.substring(startIdx, endIdx + 1)
          .replace(Regex(""",\s*([}\]])"""), "$1")
      val arrayParsed = runCatching { parseJsonArray(JSONArray(candidate)) }.getOrNull()
      if (!arrayParsed.isNullOrEmpty()) return arrayParsed
    }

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
        isEnglish = obj.optBoolean("isEnglish", true),
      )
  }

  private fun friendlyErrorMessage(err: Exception?): String {
    val msg = err?.message.orEmpty()
    return when {
      msg.contains("401") || msg.contains("403") ->
        "Your AI API key wasn't accepted. Check Settings → AI Settings."
      msg.contains("429") ->
        "The free AI tutor is busy right now. Try again in a moment."
      msg.contains("500") || msg.contains("502") || msg.contains("503") ->
        "The AI service is temporarily down. Please try again shortly."
      msg.contains("timeout", ignoreCase = true) ->
        "Explanation timed out. Tap Deep Fetch or try Gemini in AI Settings for faster replies."
      msg.contains("Unable to resolve host", ignoreCase = true) ||
        msg.contains("UnknownHost", ignoreCase = true) ->
        "No internet connection. Previously explained songs still work offline."
      msg.contains("empty_parse") || msg.contains("empty_response") ->
        "The AI reply came back incomplete. Try again or pick Gemini in AI Settings."
      else ->
        "Couldn't load explanations right now. Tap to retry, or switch model in AI Settings."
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
          .put("isEnglish", exp.isEnglish)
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
    deep: Boolean,
  ): File {
    val mode = if (deep) "deep" else "fast"
    val fingerprint = sha256("$mode|$songId|${level.name}|${sentences.size}|${sentences.first().sungText}")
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
