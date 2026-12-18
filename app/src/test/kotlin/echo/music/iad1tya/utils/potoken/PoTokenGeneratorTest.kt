package echo.music.iad1tya.utils.potoken

import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class PoTokenGeneratorTest {

  @Test
  fun getWebClientPoTokenOnMainThreadReturnsNullWithoutDeadlocking() {
    val generator = PoTokenGenerator()
    try {
      val result = generator.getWebClientPoToken(videoId = "vid123", sessionId = "sess123")
      assertNull(result)
    } finally {
      generator.close()
    }
  }
}
