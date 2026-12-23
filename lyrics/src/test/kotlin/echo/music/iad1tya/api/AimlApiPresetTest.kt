package echo.music.iad1tya.api

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AimlApiPresetTest {
  private lateinit var server: HttpServer
  private val presetBody = AtomicReference<JSONObject>()
  private val presetAuthorization = AtomicReference<String>()
  private val redirectedAuthorization = AtomicReference<String>()
  private val redirectedHit = AtomicReference(false)
  private val translatedLines = listOf("Hello", "World")
  private val port: Int
    get() = server.address.port

  @Before
  fun setUp() {
    server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/v1/chat/completions") { exchange ->
      val body = JSONObject(exchange.requestBody.bufferedReader().use { it.readText() })
      presetBody.set(body)
      presetAuthorization.set(exchange.requestHeaders.getFirst("Authorization"))
      respond(exchange, body.optBoolean("stream"))
    }
    // Sends the client to a different host name ("localhost" instead of "127.0.0.1").
    server.createContext("/redirect") { exchange ->
      exchange.requestBody.close()
      exchange.responseHeaders.set("Location", "http://localhost:$port/elsewhere")
      exchange.sendResponseHeaders(307, -1)
      exchange.close()
    }
    server.createContext("/elsewhere") { exchange ->
      val body = JSONObject(exchange.requestBody.bufferedReader().use { it.readText() })
      redirectedHit.set(true)
      redirectedAuthorization.set(exchange.requestHeaders.getFirst("Authorization"))
      respond(exchange, body.optBoolean("stream"))
    }
    server.start()
  }

  @After
  fun tearDown() {
    server.stop(0)
  }

  private fun respond(exchange: HttpExchange, streaming: Boolean) {
    val content = JSONArray(translatedLines).toString()
    val choice =
      JSONObject().put(if (streaming) "delta" else "message", JSONObject().put("content", content))
    val payload = JSONObject().put("choices", JSONArray().put(choice)).toString()
    val response = if (streaming) "data: $payload\n\ndata: [DONE]\n\n" else payload
    val bytes = response.toByteArray(Charsets.UTF_8)
    exchange.responseHeaders.set(
      "Content-Type",
      if (streaming) "text/event-stream" else "application/json",
    )
    exchange.sendResponseHeaders(200, bytes.size.toLong())
    exchange.responseBody.use { it.write(bytes) }
  }

  @Test
  fun presetTargetsExactAimlApiHostOverHttps() {
    val uri = URI(AimlApiPreset.CHAT_COMPLETIONS_URL)
    assertEquals("https", uri.scheme)
    assertEquals("api.aimlapi.com", uri.host)
    assertEquals(-1, uri.port)
    assertEquals("/v1/chat/completions", uri.path)
    assertTrue(OpenRouterService.isUrlSafe(AimlApiPreset.CHAT_COMPLETIONS_URL))
    assertEquals("AI/ML API", AimlApiPreset.NAME)
    assertEquals("openai/gpt-4o-mini", AimlApiPreset.MODELS.first())
  }

  @Test
  fun presetModelAndBearerKeyReachCompatibleEndpoint() = runBlocking {
    val result =
      OpenRouterService.translate(
        "你好\n世界",
        "en",
        "test-aimlapi-key",
        "http://127.0.0.1:$port/v1/chat/completions",
        AimlApiPreset.MODELS.first(),
        "Literal",
        maxRetries = 1,
      )
    assertEquals(translatedLines, result.getOrThrow())
    assertEquals(AimlApiPreset.MODELS.first(), presetBody.get().getString("model"))
    assertEquals("Bearer test-aimlapi-key", presetAuthorization.get())
  }

  @Test
  fun keyIsNotForwardedOnCrossHostRedirect() = runBlocking {
    val result =
      OpenRouterService.translate(
        "你好\n世界",
        "en",
        "test-aimlapi-key",
        "http://127.0.0.1:$port/redirect",
        AimlApiPreset.MODELS.first(),
        "Literal",
        maxRetries = 1,
      )
    assertEquals(translatedLines, result.getOrThrow())
    assertTrue(redirectedHit.get())
    assertNull(redirectedAuthorization.get())
  }

  @Test
  fun keyIsNotForwardedOnCrossHostRedirectWhenStreaming() = runBlocking {
    val chunks =
      OpenRouterStreamingService.streamTranslation(
          "你好\n世界",
          "en",
          "test-aimlapi-key",
          "http://127.0.0.1:$port/redirect",
          AimlApiPreset.MODELS.first(),
          "Literal",
        )
        .toList()
    assertTrue(redirectedHit.get())
    assertNull(redirectedAuthorization.get())
    assertEquals(
      translatedLines,
      (chunks.last() as OpenRouterStreamingService.StreamChunk.Complete).translatedLines,
    )
  }
}
