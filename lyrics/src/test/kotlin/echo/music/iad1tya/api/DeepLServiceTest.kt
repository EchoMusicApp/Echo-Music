package echo.music.iad1tya.api

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLServiceTest {

  @Test
  fun translateReturnsLinesAndClosesBodyOnSuccess() = runBlocking {
    val bodyClosed = AtomicBoolean(false)
    val client =
      mockClient(
        code = 200,
        body = """{"translations":[{"text":"Hola"},{"text":"Mundo"}]}""",
        onClose = { bodyClosed.set(true) },
      )

    val result =
      DeepLService.translate(
        text = "Hello\nWorld",
        targetLanguage = "ES",
        apiKey = "test-key",
        httpClient = client,
      )

    assertTrue(result.isSuccess)
    assertEquals(listOf("Hola", "Mundo"), result.getOrNull())
    assertTrue("HTTP ResponseBody must be closed after use", bodyClosed.get())
  }

  @Test
  fun translateReturnsFailureAndClosesBodyOnClientError() = runBlocking {
    val bodyClosed = AtomicBoolean(false)
    val client =
      mockClient(
        code = 403,
        body = """{"message":"Invalid auth key"}""",
        onClose = { bodyClosed.set(true) },
      )

    val result =
      DeepLService.translate(
        text = "Hello",
        targetLanguage = "ES",
        apiKey = "bad-key",
        httpClient = client,
      )

    assertTrue(result.isFailure)
    assertTrue(result.exceptionOrNull()?.message?.contains("Invalid auth key") == true)
    assertTrue("HTTP ResponseBody must be closed on error responses", bodyClosed.get())
  }

  private fun mockClient(code: Int, body: String, onClose: () -> Unit): OkHttpClient {
    return OkHttpClient.Builder()
      .addInterceptor { chain ->
        val delegate = body.toResponseBody("application/json".toMediaType())
        val trackingBody =
          object : ResponseBody() {
            override fun contentType() = delegate.contentType()

            override fun contentLength() = delegate.contentLength()

            override fun source(): BufferedSource = delegate.source()

            override fun close() {
              onClose()
              delegate.close()
            }
          }
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(code)
          .message(if (code in 200..299) "OK" else "Error")
          .body(trackingBody)
          .build()
      }
      .build()
  }
}
