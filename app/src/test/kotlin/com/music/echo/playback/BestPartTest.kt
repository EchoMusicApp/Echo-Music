package echo.music.iad1tya.playback

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BestPartTest {

  @Test
  fun parseHeatmapExtractsSortedMarkers() {
    val payload =
      """
      {
        "frameworkUpdates": {
          "entityBatchUpdate": {
            "mutations": [
              {
                "payload": {
                  "macroMarkersListEntity": {
                    "markersList": {
                      "markerType": "MARKER_TYPE_HEATMAP",
                      "markers": [
                        {"startMillis": "0", "durationMillis": "2000", "intensityScoreNormalized": 0.9},
                        {"startMillis": "2000", "durationMillis": "2000", "intensityScoreNormalized": 0.3},
                        {"startMillis": "4000", "durationMillis": "2000", "intensityScoreNormalized": 0.2},
                        {"startMillis": "6000", "durationMillis": "2000", "intensityScoreNormalized": 0.2},
                        {"startMillis": "8000", "durationMillis": "2000", "intensityScoreNormalized": 0.2},
                        {"startMillis": "10000", "durationMillis": "2000", "intensityScoreNormalized": 0.2},
                        {"startMillis": "12000", "durationMillis": "2000", "intensityScoreNormalized": 0.8},
                        {"startMillis": "14000", "durationMillis": "2000", "intensityScoreNormalized": 0.95},
                        {"startMillis": "16000", "durationMillis": "2000", "intensityScoreNormalized": 0.85},
                        {"startMillis": "18000", "durationMillis": "2000", "intensityScoreNormalized": 0.3}
                      ]
                    }
                  }
                }
              }
            ]
          }
        }
      }
      """
        .trimIndent()
    val json = Json.parseToJsonElement(payload) as JsonObject
    val heat = BestPart.parseHeatmap(json)
    assertNotNull(heat)
    assertEquals(2000L, heat!!.segmentMs)
    assertEquals(10, heat.intensity.size)
  }

  @Test
  fun peakMsFindsChorusBumpOverFallingCurve() {
    val intensity =
      MutableList(90) { i ->
        when {
          i < 3 -> 0.9f
          i in 25..34 -> 0.85f
          else -> 0.20f
        }
      }
    val heat = Heatmap(segmentMs = 2_000L, intensity = intensity)
    val peak = BestPart.peakMs(heat, durationMs = 180_000L)
    assertNotNull(peak)
    assertTrue("Expected peak near 50_000ms, got $peak", peak!! in 46_000L..56_000L)
  }

  @Test
  fun chorusMsDetectsRepeatedLyricsBlockAndSnaps() {
    val lrc =
      """
      [00:12.00]Intro verse line one
      [00:18.00]Intro verse line two
      [00:40.00]This is the chorus hook
      [00:44.00]Sing along all night
      [01:10.00]Second verse line one
      [01:30.00]This is the chorus hook
      [01:34.00]Sing along all night
      """
        .trimIndent()
    val lines = BestPart.parseLrcLines(lrc)
    val picked = BestPart.pick(heat = null, lines = lines, durationMs = 180_000L)
    assertEquals(BestPartStart.Source.LYRICS, picked.source)
    assertEquals(39_750L, picked.startMs)
  }

  @Test
  fun flatHeatmapReturnsNullPeak() {
    val heat = Heatmap(segmentMs = 2_000L, intensity = List(60) { 0.3f })
    assertNull(BestPart.peakMs(heat, durationMs = 120_000L))
  }
}
