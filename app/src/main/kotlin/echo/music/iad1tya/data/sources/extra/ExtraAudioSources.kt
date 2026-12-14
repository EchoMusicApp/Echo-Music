package echo.music.iad1tya.data.sources.extra

import com.music.echo.extensions.AddonStreamResponse

/** Third-party audio sources were removed with extensions. */
object ExtraAudioSources {
  @Suppress("UNUSED_PARAMETER")
  suspend fun resolveAsAddonStream(
    title: String?,
    artist: String?,
    enableMonochrome: Boolean,
    enableJioSaavn: Boolean,
  ): AddonStreamResponse? = null
}
