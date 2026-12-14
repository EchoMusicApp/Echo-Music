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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class KiloPresetTest {
  private lateinit var server: HttpServer
  private val requestBody = AtomicReference<JSONObject>()
  private val authorizationHeader = AtomicReference<String?>()
  private val translatedLines = listOf("Hello", "World")
  private val port: Int
    get() = server.address.port

  @Before
  fun setUp() {
    server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/api/gateway/chat/completions") { exchange ->
      val body = JSONObject(exchange.requestBody.bufferedReader().use { it.readText() })
      requestBody.set(body)
      authorizationHeader.set(exchange.requestHeaders.getFirst("Authorization"))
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
  fun presetTargetsKiloGatewayWithoutApiKey() {
    val uri = URI(KiloPreset.CHAT_COMPLETIONS_URL)
    assertEquals("https", uri.scheme)
    assertEquals("api.kilo.ai", uri.host)
    assertEquals("/api/gateway/chat/completions", uri.path)
    assertTrue(OpenRouterService.isUrlSafe(KiloPreset.CHAT_COMPLETIONS_URL))
    assertEquals("Kilo", KiloPreset.NAME)
    assertEquals("kilo-auto/free", KiloPreset.DEFAULT_MODEL)
    assertFalse(KiloPreset.requiresApiKey(KiloPreset.NAME))
    assertTrue(KiloPreset.requiresApiKey("OpenRouter"))
  }

  @Test
  fun nonStreamingTranslationOmitsAuthorizationHeaderWhenKeyIsBlank() = runBlocking {
    val result =
      OpenRouterService.translate(
        text = "Hola\nMundo",
        targetLanguage = "English",
        apiKey = "",
        baseUrl = "http://127.0.0.1:$port/api/gateway/chat/completions",
        model = KiloPreset.DEFAULT_MODEL,
        mode = "Literal",
        maxRetries = 1,
      )
    assertEquals(translatedLines, result.getOrThrow())
    assertEquals(KiloPreset.DEFAULT_MODEL, requestBody.get().getString("model"))
    assertNull(authorizationHeader.get())
  }

  @Test
  fun streamingTranslationOmitsAuthorizationHeaderWhenKeyIsBlank() = runBlocking {
    val chunks =
      OpenRouterStreamingService.streamTranslation(
          text = "Hola\nMundo",
          targetLanguage = "English",
          apiKey = "",
          baseUrl = "http://127.0.0.1:$port/api/gateway/chat/completions",
          model = KiloPreset.DEFAULT_MODEL,
          mode = "Literal",
        )
        .toList()
    val complete =
      chunks.filterIsInstance<OpenRouterStreamingService.StreamChunk.Complete>().single()
    assertEquals(translatedLines, complete.translatedLines)
    assertEquals(KiloPreset.DEFAULT_MODEL, requestBody.get().getString("model"))
    assertNull(authorizationHeader.get())
  }
}
