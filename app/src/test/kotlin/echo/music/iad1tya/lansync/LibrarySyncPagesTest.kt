package echo.music.iad1tya.lansync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySyncPagesTest {
  private val transferId = "00112233445566778899aabbccddeeff"

  @Test
  fun reassemblesALargeUtf8BundleAcrossPageBoundaries() {
    val bundle =
      ("{\"senderId\":\"phone\",\"title\":\"" + "音🌙é".repeat(550_000) + "\"}").encodeToByteArray()
    assertTrue(bundle.size > 4 * 1024 * 1024)
    val received = LibrarySyncBuffer()

    for (index in 0..2) {
      val page =
        LibrarySyncPage.fromBundle("phone", transferId, LibrarySyncOperation.Upload, index, bundle)
      assertTrue(requireNotNull(page.data).length < 4 * 1024 * 1024)
      val complete = received.append(page, page.decodeData())
      if (index < 2) {
        assertNull(complete)
      } else {
        assertArrayEquals(bundle, complete)
      }
    }
  }

  @Test
  fun acceptsOnlyOrderedPagesAndRejectsExcessPages() {
    val page =
      LibrarySyncPage.fromBundle(
        "phone",
        transferId,
        LibrarySyncOperation.Download,
        0,
        byteArrayOf(1),
      )
    val received = LibrarySyncBuffer()
    assertEquals(
      409,
      assertThrows(LibrarySyncPageError::class.java) {
          received.append(page.copy(index = 1), page.decodeData())
        }
        .status,
    )
    assertArrayEquals(byteArrayOf(1), received.append(page, page.decodeData()))
    assertEquals(
      409,
      assertThrows(LibrarySyncPageError::class.java) {
          received.append(page, page.decodeData())
        }
        .status,
    )

    val fullPage =
      LibrarySyncPage.fromBundle(
        "phone",
        transferId,
        LibrarySyncOperation.Upload,
        0,
        ByteArray(LIBRARY_SYNC_PAGE_BYTES),
      )
    assertEquals(
      413,
      assertThrows(LibrarySyncPageError::class.java) {
          fullPage.copy(index = MAX_LIBRARY_SYNC_PAGES - 1, last = false).decodeData()
        }
        .status,
    )
  }
}
