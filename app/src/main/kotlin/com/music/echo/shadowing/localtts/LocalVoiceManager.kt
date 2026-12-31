package echo.music.iad1tya.shadowing.localtts

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

data class VoiceDownloadState(
  val voiceId: String? = null,
  val progress: Float = 0f,
  val statusLabel: String = "",
  val error: String? = null,
  val failedVoiceId: String? = null,
) {
  val isDownloading: Boolean get() = voiceId != null
}

/**
 * Downloads and stores offline Piper & Kokoro ONNX voice models + CMUdict under
 * `filesDir/shadowing_voices/` (persistent, safe from Android cache trimming).
 */
class LocalVoiceManager(context: Context) {

  val voicesDir: File = File(context.applicationContext.filesDir, "shadowing_voices").apply { mkdirs() }
  val cmuDictFile: File = File(voicesDir, LocalVoiceCatalog.CMUDICT_FILE_NAME)

  private val downloadMutex = Mutex()

  private val httpClient =
    HttpClient(OkHttp) {
      install(HttpTimeout) {
        connectTimeoutMillis = 20_000
        requestTimeoutMillis = 600_000
        socketTimeoutMillis = 60_000
      }
    }

  private val _downloadState = MutableStateFlow(VoiceDownloadState())
  val downloadState: StateFlow<VoiceDownloadState> = _downloadState.asStateFlow()

  private val _installedIds = MutableStateFlow(computeInstalledIds())
  val installedIds: StateFlow<Set<String>> = _installedIds.asStateFlow()

  fun isInstalled(spec: LocalVoiceSpec): Boolean {
    val modelOk = File(voicesDir, spec.modelFileName).let { it.exists() && it.length() >= spec.minModelBytes }
    val cfgOk = File(voicesDir, spec.configFileName).let { it.exists() && it.length() >= spec.minConfigBytes }
    val packOk =
      spec.voicePackFileName == null ||
        File(voicesDir, spec.voicePackFileName).let { it.exists() && it.length() >= spec.minVoicePackBytes }
    val dictOk = cmuDictFile.exists() && cmuDictFile.length() >= LocalVoiceCatalog.CMUDICT_MIN_BYTES
    return modelOk && cfgOk && packOk && dictOk
  }

  fun modelFile(spec: LocalVoiceSpec): File = File(voicesDir, spec.modelFileName)
  fun configFile(spec: LocalVoiceSpec): File = File(voicesDir, spec.configFileName)
  fun voicePackFile(spec: LocalVoiceSpec): File? = spec.voicePackFileName?.let { File(voicesDir, it) }

  fun totalDiskBytes(): Long =
    voicesDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

  suspend fun downloadVoice(spec: LocalVoiceSpec): Result<Unit> =
    withContext(Dispatchers.IO) {
      if (!downloadMutex.tryLock()) {
        return@withContext Result.failure(IllegalStateException("Another voice download is in progress."))
      }
      try {
        // 1. Download shared CMUdict once (~3.6 MB)
        if (!cmuDictFile.exists() || cmuDictFile.length() < LocalVoiceCatalog.CMUDICT_MIN_BYTES) {
          _downloadState.value = VoiceDownloadState(spec.id, 0.02f, "Downloading English dictionary…")
          downloadFile(
            url = LocalVoiceCatalog.CMUDICT_URL,
            dest = cmuDictFile,
            minBytes = LocalVoiceCatalog.CMUDICT_MIN_BYTES,
            expectedSha256 = LocalVoiceCatalog.CMUDICT_EXPECTED_SHA256,
          ) { frac ->
            _downloadState.value = VoiceDownloadState(spec.id, 0.02f + frac * 0.08f, "Downloading English dictionary…")
          }
        }

        // 2. Download config / tokenizer JSON
        val cfgFile = configFile(spec)
        if (!cfgFile.exists() || cfgFile.length() < spec.minConfigBytes) {
          _downloadState.value = VoiceDownloadState(spec.id, 0.10f, "Downloading voice config…")
          downloadFile(
            url = spec.configUrl,
            dest = cfgFile,
            minBytes = spec.minConfigBytes,
            expectedSha256 = spec.expectedConfigSha256,
          ) {}
        }

        // 3. Download ONNX model (shared between Kokoro voices!)
        val mdlFile = modelFile(spec)
        if (!mdlFile.exists() || mdlFile.length() < spec.minModelBytes) {
          _downloadState.value = VoiceDownloadState(spec.id, 0.12f, "Downloading ${spec.displayName}…")
          downloadFile(
            url = spec.modelUrl,
            dest = mdlFile,
            minBytes = spec.minModelBytes,
            expectedSha256 = spec.expectedModelSha256,
          ) { frac ->
            val pct = (frac * 100).toInt()
            _downloadState.value =
              VoiceDownloadState(
                voiceId = spec.id,
                progress = 0.12f + frac * 0.80f,
                statusLabel = "Downloading voice model ($pct%)…",
              )
          }
        }

        // 4. Optional voice embedding pack (Kokoro only, ~0.5 MB)
        val packFile = voicePackFile(spec)
        if (packFile != null && spec.voicePackUrl != null && (!packFile.exists() || packFile.length() < spec.minVoicePackBytes)) {
          _downloadState.value = VoiceDownloadState(spec.id, 0.94f, "Downloading voice style…")
          downloadFile(
            url = spec.voicePackUrl,
            dest = packFile,
            minBytes = spec.minVoicePackBytes,
            expectedSha256 = spec.expectedVoicePackSha256,
          ) {}
        }

        _installedIds.value = computeInstalledIds()
        _downloadState.value = VoiceDownloadState()
        Result.success(Unit)
      } catch (cancel: kotlinx.coroutines.CancellationException) {
        _downloadState.value = VoiceDownloadState()
        throw cancel
      } catch (err: Exception) {
        val msg =
          when {
            err.message?.contains("Unable to resolve host", ignoreCase = true) == true ||
              err.message?.contains("UnknownHost", ignoreCase = true) == true ->
              "No internet connection to download the voice model."
            err.message?.contains("Incomplete download", ignoreCase = true) == true ->
              "Download was interrupted before finishing. Tap Retry to try again."
            err.message?.contains("checksum", ignoreCase = true) == true ->
              "Downloaded file failed integrity check. Tap Retry."
            else -> "Voice download failed. Check your connection and try again."
          }
        _downloadState.value = VoiceDownloadState(error = msg, failedVoiceId = spec.id)
        Result.failure(Exception(msg))
      } finally {
        downloadMutex.unlock()
      }
    }

  fun deleteVoice(spec: LocalVoiceSpec) {
    voicePackFile(spec)?.delete()
    // Only remove model/config if no other installed voice shares them
    val stillUsed =
      LocalVoiceCatalog.voices.any { other ->
        other.id != spec.id &&
          other.modelFileName == spec.modelFileName &&
          isInstalled(other)
      }
    if (!stillUsed) {
      modelFile(spec).delete()
      configFile(spec).delete()
    }
    val remaining = computeInstalledIds()
    if (remaining.isEmpty()) {
      cmuDictFile.delete()
    }
    _installedIds.value = remaining
  }

  fun clearAllVoices() {
    voicesDir.listFiles()?.forEach { it.delete() }
    _installedIds.value = emptySet()
  }

  fun clearDownloadError() {
    if (!_downloadState.value.isDownloading) {
      _downloadState.value = VoiceDownloadState()
    }
  }

  private fun computeInstalledIds(): Set<String> =
    LocalVoiceCatalog.voices.filter { isInstalled(it) }.map { it.id }.toSet()

  private suspend fun downloadFile(
    url: String,
    dest: File,
    minBytes: Long,
    expectedSha256: String?,
    onProgress: (Float) -> Unit,
  ) {
    val tmp = File.createTempFile("${dest.name}.", ".tmp", dest.parentFile ?: voicesDir)
    try {
      var expectedTotalBytes = -1L
      var downloaded = 0L
      val digest = if (!expectedSha256.isNullOrBlank()) MessageDigest.getInstance("SHA-256") else null
      httpClient.prepareGet(url).execute { response ->
        if (!response.status.isSuccess()) {
          throw IllegalStateException("HTTP ${response.status.value}")
        }
        expectedTotalBytes = response.contentLength() ?: -1L
        val channel = response.bodyAsChannel()
        val buffer = ByteArray(32 * 1024)
        FileOutputStream(tmp).use { out ->
          while (true) {
            val read = channel.readAvailable(buffer, 0, buffer.size)
            if (read <= 0) break
            out.write(buffer, 0, read)
            digest?.update(buffer, 0, read)
            downloaded += read
            if (expectedTotalBytes > 0L) {
              onProgress((downloaded.toFloat() / expectedTotalBytes.toFloat()).coerceIn(0f, 1f))
            }
          }
        }
      }
      if (!tmp.exists() || downloaded == 0L) throw IllegalStateException("Empty download")
      if (expectedTotalBytes > 0L && downloaded != expectedTotalBytes) {
        throw IllegalStateException("Incomplete download ($downloaded/$expectedTotalBytes bytes)")
      }
      if (downloaded < minBytes) {
        throw IllegalStateException("Incomplete download ($downloaded < $minBytes bytes)")
      }
      if (digest != null && expectedSha256 != null) {
        val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actualHex.equals(expectedSha256.trim(), ignoreCase = true)) {
          throw IllegalStateException("SHA-256 checksum mismatch")
        }
      }
      if (dest.exists()) dest.delete()
      if (!tmp.renameTo(dest)) {
        tmp.copyTo(dest, overwrite = true)
        tmp.delete()
      }
    } catch (e: Exception) {
      tmp.delete()
      throw e
    }
  }

  fun close() {
    httpClient.close()
  }
}
