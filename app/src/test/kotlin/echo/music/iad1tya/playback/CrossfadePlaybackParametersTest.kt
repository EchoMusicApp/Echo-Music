package echo.music.iad1tya.playback

import androidx.media3.common.PlaybackParameters
import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadePlaybackParametersTest {

  @Test
  fun customSpeedAndPitchCarryOverToIncomingPlayer() {
    val custom = PlaybackParameters(1.25f, 0.9f)

    assertEquals(custom, incomingCrossfadePlaybackParameters { custom })
  }

  @Test
  fun defaultParametersStayDefault() {
    assertEquals(
      PlaybackParameters.DEFAULT,
      incomingCrossfadePlaybackParameters { PlaybackParameters.DEFAULT },
    )
  }

  @Test
  fun unreadableParametersFallBackToDefaults() {
    assertEquals(
      PlaybackParameters.DEFAULT,
      incomingCrossfadePlaybackParameters { throw IllegalStateException("released") },
    )
  }
}
