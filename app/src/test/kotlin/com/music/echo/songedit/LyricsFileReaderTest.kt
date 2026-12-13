package com.music.echo.songedit

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsFileReaderTest {

  private fun parse(text: String): String? = LyricsFileReader.parse(text.toByteArray())

  @Test
  fun prettyPrintedTtmlKeepsEveryWordOnItsTimedLine() {
    val ttml =
      """
      <tt xmlns="http://www.w3.org/ns/ttml">
        <body>
          <div>
            <p begin="00:01.000" end="00:03.000">
              <span begin="00:01.000" end="00:02.000">Hello</span>
              <span begin="00:02.000" end="00:03.000">world</span>
            </p>
            <p begin="00:04.500" end="00:06.000">Second<br/>line</p>
          </div>
        </body>
      </tt>
      """
        .trimIndent()

    assertEquals("[00:01.00]Hello world\n[00:04.50]Second line", parse(ttml))
  }

  @Test
  fun ttmlSyllableSpansWithoutWhitespaceStayJoined() {
    val ttml =
      """<tt><body><div><p begin="00:01.000"><span begin="00:01.000">Hel</span><span begin="00:01.500">lo</span> <span begin="00:02.000">there</span></p></div></body></tt>"""

    assertEquals("[00:01.00]Hello there", parse(ttml))
  }

  @Test
  fun srtCuesAreConvertedToLrc() {
    val srt =
      """
      1
      00:00:01,500 --> 00:00:03,000
      First cue

      2
      00:01:02,250 --> 00:01:04,000
      Second
      cue
      """
        .trimIndent()

    assertEquals("[00:01.50]First cue\n[01:02.25]Second cue", parse(srt))
  }

  @Test
  fun lrcIsReturnedUnchanged() {
    val lrc = "[00:01.00]First line\n[00:02.50]Second line"

    assertEquals(lrc, parse(lrc))
  }
}
