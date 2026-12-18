package echo.music.iad1tya.data

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.test.runTest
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class SponsorBlockRepositoryTest {

  @Test
  fun getSkipSegmentsParsesResponseAndClosesBody() = runTest {
    val bodyClosed = AtomicBoolean(false)
    val client =
      mockClient(
        code = 200,
        body = """[{"segment":[10.5,25.0],"UUID":"u1","category":"sponsor","actionType":"skip"}]""",
        onClose = { bodyClosed.set(true) },
      )
    val repo = SponsorBlockRepository(client)

    val segments = repo.getSkipSegments("vid123")

    assertEquals(1, segments.size)
    assertEquals("sponsor", segments[0].category)
    assertEquals(listOf(10.5f, 25.0f), segments[0].segment)
    assertTrue("HTTP ResponseBody must be closed after use", bodyClosed.get())
  }

  @Test
  fun getSkipSegmentsReturnsEmptyAndClosesBodyOnError() = runTest {
    val bodyClosed = AtomicBoolean(false)
    val client =
      mockClient(
        code = 404,
        body = "Not Found",
        onClose = { bodyClosed.set(true) },
      )
    val repo = SponsorBlockRepository(client)

    val segments = repo.getSkipSegments("missing")

    assertTrue(segments.isEmpty())
    assertTrue("HTTP ResponseBody must be closed on non-2xx responses", bodyClosed.get())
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
