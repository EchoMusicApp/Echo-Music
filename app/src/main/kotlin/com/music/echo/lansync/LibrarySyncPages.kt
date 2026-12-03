package echo.music.iad1tya.lansync

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.StandardCharsets
import java.util.Base64
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

internal const val LIBRARY_SYNC_PAGE_PATH = "/v1/sync/page"
internal const val LIBRARY_SYNC_PAGE_BYTES = 2 * 1024 * 1024
internal const val MAX_LIBRARY_SYNC_PAGES = 16
internal const val MAX_LIBRARY_SYNC_BYTES = LIBRARY_SYNC_PAGE_BYTES * MAX_LIBRARY_SYNC_PAGES

internal class LibrarySyncPageError(val status: Int) : IOException("Library sync page rejected")

internal fun decodeLibrarySyncBundle(bytes: ByteArray, peerId: String): JSONObject {
  val json =
    try {
      val text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
      val token = JSONTokener(text)
      val value = token.nextValue() as? JSONObject ?: throw LibrarySyncPageError(400)
      if (token.nextClean() != '\u0000') throw LibrarySyncPageError(400)
      value
    } catch (_: CharacterCodingException) {
      throw LibrarySyncPageError(400)
    } catch (_: JSONException) {
      throw LibrarySyncPageError(400)
    }
  if (json.opt("senderId") != peerId) throw LibrarySyncPageError(403)
  return json
}

internal enum class LibrarySyncOperation(val wireName: String) {
  Upload("upload"),
  Download("download"),
}

internal data class LibrarySyncPage(
  val senderId: String,
  val transferId: String,
  val operation: LibrarySyncOperation,
  val index: Int,
  val data: String? = null,
  val last: Boolean = false,
) {
  fun toJson(): JSONObject =
    JSONObject()
      .put("senderId", senderId)
      .put("transferId", transferId)
      .put("op", operation.wireName)
      .put("page", index)
      .put("data", data)
      .put("last", last)

  fun decodeData(): ByteArray {
    val encoded = data ?: throw LibrarySyncPageError(400)
    val maxEncodedLength = (LIBRARY_SYNC_PAGE_BYTES + 2) / 3 * 4
    if (encoded.isEmpty() || encoded.length > maxEncodedLength || encoded.length % 4 != 0) {
      throw LibrarySyncPageError(400)
    }
    val bytes =
      try {
        Base64.getDecoder().decode(encoded)
      } catch (_: IllegalArgumentException) {
        throw LibrarySyncPageError(400)
      }
    if (
      bytes.isEmpty() ||
        bytes.size > LIBRARY_SYNC_PAGE_BYTES ||
        (!last && bytes.size != LIBRARY_SYNC_PAGE_BYTES)
    ) {
      throw LibrarySyncPageError(400)
    }
    if (!last && index == MAX_LIBRARY_SYNC_PAGES - 1) throw LibrarySyncPageError(413)
    return bytes
  }

  companion object {
    private val transferIdPattern = Regex("[0-9a-f]{32}")

    fun parse(value: JSONObject): LibrarySyncPage {
      val senderId = value.opt("senderId") as? String ?: throw LibrarySyncPageError(400)
      val transferId = value.opt("transferId") as? String ?: throw LibrarySyncPageError(400)
      if (!transferIdPattern.matches(transferId)) throw LibrarySyncPageError(400)
      val op =
        LibrarySyncOperation.entries.firstOrNull { it.wireName == value.opt("op") }
          ?: throw LibrarySyncPageError(400)
      val index = value.opt("page") as? Int ?: throw LibrarySyncPageError(400)
      if (index !in 0 until MAX_LIBRARY_SYNC_PAGES) throw LibrarySyncPageError(400)
      val data = value.opt("data")?.let { it as? String ?: throw LibrarySyncPageError(400) }
      val last =
        value.opt("last")?.let { it as? Boolean ?: throw LibrarySyncPageError(400) } ?: false
      return LibrarySyncPage(senderId, transferId, op, index, data, last)
    }

    fun fromBundle(
      senderId: String,
      transferId: String,
      operation: LibrarySyncOperation,
      index: Int,
      bundle: ByteArray,
    ): LibrarySyncPage {
      if (bundle.size > MAX_LIBRARY_SYNC_BYTES) throw LibrarySyncPageError(413)
      if (index !in 0 until MAX_LIBRARY_SYNC_PAGES) throw LibrarySyncPageError(409)
      val start = index * LIBRARY_SYNC_PAGE_BYTES
      if (start >= bundle.size) throw LibrarySyncPageError(409)
      val end = (start + LIBRARY_SYNC_PAGE_BYTES).coerceAtMost(bundle.size)
      val data = Base64.getEncoder().encodeToString(bundle.copyOfRange(start, end))
      return LibrarySyncPage(senderId, transferId, operation, index, data, end == bundle.size)
    }
  }
}

/** A bundle is visible only after the complete ordered byte stream arrives. */
internal class LibrarySyncBuffer {
  private val contents = ByteArrayOutputStream()
  private var next = 0
  private var complete = false

  fun append(page: LibrarySyncPage, bytes: ByteArray): ByteArray? {
    if (complete || page.index != next) throw LibrarySyncPageError(409)
    if (contents.size() + bytes.size > MAX_LIBRARY_SYNC_BYTES) throw LibrarySyncPageError(413)
    contents.write(bytes)
    next++
    complete = page.last
    return if (complete) contents.toByteArray() else null
  }
}
