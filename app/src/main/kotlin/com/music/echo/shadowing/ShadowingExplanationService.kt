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
 * Feature 2 engine: generates grounded, per-sentence English tutor explanations (plain English,
 * singer's intent, idioms & cultural references like "Arizona sky" / "California gold", and
 * connected-speech listening tips) in a single Ktor request per song.
 *
 * Reuses Echo Music's existing [Wikipedia.fetchSongStory] for backstory grounding and caches JSON
 * on disk under `filesDir/shadowing_explanations/` so explained songs load instantly offline.
 */
object ShadowingExplanationService {

  private val httpClient =
    HttpClient(OkHttp) {
      install(HttpTimeout) {
        connectTimeoutMillis = 20_000
        requestTimeoutMillis = 90_000
        socketTimeoutMillis = 60_000
      }
    }

  suspend fun explainSong(
    context: Context,
    songId: String,
    title: String,
    artist: String?,
    album: String?,
    sentences: List<ShadowingSentence>,
    config: AiExplanationConfig,
    forceRefresh: Boolean = false,
  ): Result<Map<Int, SentenceExplanation>> =
    withContext(Dispatchers.IO) {
      runCatching {
        require(sentences.isNotEmpty()) { "Load synced lyrics before explaining this song." }

        val cacheFile = cacheFileFor(context, songId, sentences, config.level)
        if (!forceRefresh && cacheFile.exists()) {
          val cached = parseCachedMap(cacheFile.readText())
          if (cached.isNotEmpty()) return@runCatching cached
        }

        // Ground cultural/geographic references with Echo Music's existing Wikipedia lookup
        val backstory =
          runCatching {
            Wikipedia.fetchSongStory(title, artist, album)?.extract?.take(900)
          }.getOrNull()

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

        // If user selected a provider requiring an API key without entering one, fall back to Kilo free gateway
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

        val systemPrompt =
          """
          You are a warm, crystal-clear English song tutor helping a non-native English speaker understand lyrics deeply — just like top YouTube "Learn English with Songs" lessons.
          ${config.level.promptGuidance}

          Output ONLY a valid JSON array (no markdown prose outside JSON). Each item corresponds to one sentence ID:
          [
            {
              "id": 0,
              "standardEnglish": "Plain everyday English rewriting slang/contractions/poetic order",
              "meaning": "1-2 concise sentences explaining what the singer actually means and feels",
              "references": [
                {"phrase": "Arizona sky", "explanation": "Short clear meaning of this idiom, metaphor, or cultural/story reference"}
              ],
              "listeningTip": "Brief note on connected speech, dropped sounds, or why words blur when sung (e.g. 'wanna' = 'want to', 'burnin' = 'burning')"
            }
          ]

          Rules:
          - Cover every provided sentence id exactly once.
          - Explain metaphors, place names, cultural references, and idioms plainly using the song backstory when relevant.
          - Keep "meaning" crisp and easy to speak aloud (under 28 words).
          - If a line has no special reference, return "references": [].
          """.trimIndent()

        val numberedLyrics =
          sentences.joinToString("\n") { s ->
            "[${s.id}] ${s.sungText}"
          }

        val userPrompt =
          buildString {
            appendLine("Song: $title")
            if (!artist.isNullOrBlank()) appendLine("Artist: $artist")
            if (!album.isNullOrBlank()) appendLine("Album: $album")
            if (!backstory.isNullOrBlank()) {
              appendLine()
              appendLine("Song backstory (use for accurate cultural/place references):")
              appendLine(backstory)
            }
            appendLine()
            appendLine("Lyrical sentences:")
            appendLine(numberedLyrics)
          }

        val requestJson =
          JSONObject().apply {
            if (finalModel.isNotBlank()) put("model", finalModel)
            if (isAnthropic) {
              put("system", systemPrompt)
              put(
                "messages",
                JSONArray().put(JSONObject().put("role", "user").put("content", userPrompt)),
              )
            } else {
              put(
                "messages",
                JSONArray()
                  .put(JSONObject().put("role", "system").put("content", systemPrompt))
                  .put(JSONObject().put("role", "user").put("content", userPrompt)),
              )
            }
            put("temperature", 0.35)
            put("max_tokens", 3000)
          }

        val response =
          httpClient.post(finalUrl) {
            if (finalKey.isNotBlank()) {
              if (isAnthropic) header("x-api-key", finalKey)
              else header("Authorization", "Bearer $finalKey")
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
          throw IllegalStateException("AI explanation failed (HTTP ${response.status.value})")
        }

        val assistantText = extractAssistantContent(bodyText)
          ?: throw IllegalStateException("AI returned an empty response.")
        val parsed = parseExplanationArray(assistantText)
        if (parsed.isEmpty()) {
          throw IllegalStateException("Could not parse explanation format. Try again or switch model in AI Settings.")
        }

        cacheFile.parentFile?.mkdirs()
        cacheFile.writeText(serializeMap(parsed))
        parsed
      }
    }

  private fun extractAssistantContent(responseBody: String): String? {
    val json = JSONObject(responseBody)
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

  private fun parseExplanationArray(rawContent: String): Map<Int, SentenceExplanation> {
    val cleaned =
      rawContent
        .trim()
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()
    val startIdx = cleaned.indexOf('[')
    val endIdx = cleaned.lastIndexOf(']')
    if (startIdx < 0 || endIdx <= startIdx) return emptyMap()

    val array = JSONArray(cleaned.substring(startIdx, endIdx + 1))
    val map = linkedMapOf<Int, SentenceExplanation>()
    for (i in 0 until array.length()) {
      val obj = array.optJSONObject(i) ?: continue
      val id = obj.optInt("id", i)
      val meaning = obj.optString("meaning").trim()
      if (meaning.isEmpty()) continue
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
      map[id] =
        SentenceExplanation(
          standardEnglish = obj.optString("standardEnglish").trim().takeIf { it.isNotEmpty() },
          meaning = meaning,
          references = refs,
          listeningTip = obj.optString("listeningTip").trim().takeIf { it.isNotEmpty() },
        )
    }
    return map
  }

  private fun serializeMap(map: Map<Int, SentenceExplanation>): String {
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
    return arr.toString()
  }

  private fun parseCachedMap(raw: String): Map<Int, SentenceExplanation> =
    runCatching { parseExplanationArray(raw) }.getOrDefault(emptyMap())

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
