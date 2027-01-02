package echo.music.iad1tya.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException
import java.io.InterruptedIOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** An addon stream failing: retried where it is, then played from YouTube, never mixed with it. */
@RunWith(RobolectricTestRunner::class)
class AddonFallbackDataSourceTest {
  /** Opens and reads as scripted: an entry is the error it throws, null is a success. */
  private class Upstream : DataSource {
    val opens = ArrayDeque<IOException?>()
    val reads = ArrayDeque<IOException?>()
    val opened = mutableListOf<DataSpec>()
    var closes = 0

    override fun open(dataSpec: DataSpec): Long {
      opened += dataSpec
      opens.removeFirstOrNull()?.let { throw it }
      return dataSpec.length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
      reads.removeFirstOrNull()?.let { throw it }
      return length
    }

    override fun close() {
      closes++
    }

    override fun getUri(): Uri? = null

    override fun addTransferListener(transferListener: TransferListener) = Unit
  }

  private class Host : AddonFallbackDataSource.Host {
    var addon = true
    var pacing = 0
    val failed = mutableListOf<Boolean>()
    val handedOver = mutableListOf<String>()

    override fun isAddonFailure(mediaId: String, error: IOException) =
      addon && error !is InterruptedIOException

    override fun playsFromAddon(mediaId: String) = addon

    override fun onPacing() {
      pacing++
    }

    override fun onAddonFailed(mediaId: String, paced: Boolean) {
      failed += paced
      addon = false
    }

    override fun onHandOver(mediaId: String, paced: Boolean, reason: String) {
      handedOver += reason
      addon = false
    }
  }

  private val upstream = Upstream()
  private val host = Host()
  private val waits = mutableListOf<Long>()
  private val source = AddonFallbackDataSource(upstream, host) { waits += it }
  private val buffer = ByteArray(100)

  private fun spec(position: Long = 0, length: Long = C.LENGTH_UNSET.toLong(), key: String? = "song") =
    DataSpec.Builder()
      .setUri("https://example.com/a")
      .setKey(key)
      .setPosition(position)
      .setLength(length)
      .build()

  private fun refusal(code: Int) =
    HttpDataSource.InvalidResponseCodeException(code, null, null, emptyMap(), spec(), ByteArray(0))

  @Test
  fun refusedAtTheStart_opensTheOtherStreamInItsPlace() {
    upstream.opens += refusal(404)
    source.open(spec())
    assertEquals(2, upstream.opened.size)
    assertEquals(listOf(false), host.failed)
    assertTrue(host.handedOver.isEmpty())
    assertTrue(waits.isEmpty())
    assertEquals(100, source.read(buffer, 0, 100))
  }

  @Test
  fun pacedAtTheStart_isAskedOnceMoreBeforeYouTube() {
    upstream.opens += refusal(429)
    source.open(spec())
    assertEquals(listOf(1_000L), waits)
    assertEquals(1, host.pacing)
    assertTrue(host.failed.isEmpty())

    val second = AddonFallbackDataSource(upstream, host) { waits += it }
    upstream.opens += listOf(refusal(429), refusal(429))
    second.open(spec())
    assertEquals(listOf(true), host.failed)
  }

  @Test
  fun failedAfterSomeBytes_goesOnFromTheSamePlace() {
    source.open(spec(position = 50, length = 1_000))
    source.read(buffer, 0, 100)
    source.read(buffer, 0, 100)
    upstream.reads += IOException("reset")
    assertEquals(100, source.read(buffer, 0, 100))
    assertEquals(250L, upstream.opened.last().position)
    assertEquals(800L, upstream.opened.last().length)
    assertTrue(host.handedOver.isEmpty())

    // The bytes read by the retry count too.
    upstream.reads += IOException("reset")
    source.read(buffer, 0, 100)
    assertEquals(350L, upstream.opened.last().position)
  }

  @Test
  fun retriesUsedUp_handsTheSongOverWhereItIs() {
    source.open(spec())
    source.read(buffer, 0, 100)
    upstream.reads += IOException("reset")
    upstream.opens += listOf(IOException("gone"), IOException("gone"))
    assertThrows(IOException::class.java) { source.read(buffer, 0, 100) }
    assertEquals(listOf(1_000L, 2_000L), waits)
    assertEquals(1, host.handedOver.size)
    assertTrue(host.handedOver.single().endsWith("at byte 100"))
    // Its reader has read FLAC: nothing more comes from this source, YouTube's bytes least of all.
    val opens = upstream.opened.size
    assertThrows(IOException::class.java) { source.read(buffer, 0, 100) }
    assertThrows(IOException::class.java) { source.open(spec(position = 100)) }
    assertEquals(opens, upstream.opened.size)
  }

  @Test
  fun reopenedFromAnotherSource_isHandedOver() {
    source.open(spec())
    source.read(buffer, 0, 100)
    val moving =
      object : AddonFallbackDataSource.Host by host {
        override fun playsFromAddon(mediaId: String) = false
      }
    val other = AddonFallbackDataSource(upstream, moving) { waits += it }
    other.open(spec())
    other.read(buffer, 0, 100)
    upstream.reads += IOException("reset")
    assertThrows(IOException::class.java) { other.read(buffer, 0, 100) }
    assertEquals(1, host.handedOver.size)
  }

  @Test
  fun seekBackToTheStart_neverSwapsTheStreamUnderTheReader() {
    source.open(spec())
    source.close()
    upstream.opens += listOf(refusal(404), refusal(404), refusal(404))
    assertThrows(IOException::class.java) { source.open(spec()) }
    assertTrue(host.failed.isEmpty())
    assertEquals(1, host.handedOver.size)
  }

  @Test
  fun canceledLoad_isNotAFailure() {
    source.open(spec())
    upstream.reads += InterruptedIOException("canceled")
    assertThrows(InterruptedIOException::class.java) { source.read(buffer, 0, 100) }
    assertTrue(waits.isEmpty())
    assertTrue(host.handedOver.isEmpty())
  }

  @Test
  fun canceledWhileWaiting_stopsWithoutFallingBack() {
    val canceled = AddonFallbackDataSource(upstream, host) { throw InterruptedException() }
    canceled.open(spec())
    upstream.reads += IOException("reset")
    assertThrows(InterruptedIOException::class.java) { canceled.read(buffer, 0, 100) }
    assertTrue(Thread.interrupted())
    assertTrue(host.handedOver.isEmpty())
  }

  @Test
  fun songsNotFromTheAddon_failAsBefore() {
    host.addon = false
    upstream.opens += IOException("offline")
    assertThrows(IOException::class.java) { source.open(spec()) }
    upstream.opens += IOException("offline")
    host.addon = true
    assertThrows(IOException::class.java) { source.open(spec(key = null)) }
    assertEquals(2, upstream.opened.size)
  }
}
