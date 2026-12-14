package com.music.echo.extensions

import com.music.innertube.models.SongItem
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable

@Serializable
data class AddonEndpoint(
  val id: String,
  val name: String,
  val url: String,
  val enabled: Boolean = true,
)

@Serializable
data class AddonSearchResponse(
  val tracks: List<AddonTrack> = emptyList(),
)

@Serializable
data class AddonTrack(
  val id: String = "",
  val title: String = "",
  val artist: String = "",
  val duration: Int? = null,
  val artworkURL: String? = null,
  val albumArtworkURL: String? = null,
)

@Serializable
data class AddonStreamResponse(
  val url: String = "",
  val format: String = "",
  val quality: String = "",
  val streamQuality: String = "",
  val audioQuality: String = "",
  val codec: String? = null,
)

@Serializable
data class AddonManifest(
  val id: String = "",
  val name: String = "",
  val version: String = "",
)

/** Extensions were removed from the app; playback still asks, and always gets "none". */
@Singleton
class ExtensionManager @Inject constructor() {
  suspend fun hasEnabledAddons(): Boolean = false

  suspend fun search(query: String): List<SongItem> = emptyList()

  suspend fun getStreamUrl(fullId: String): String? = null

  suspend fun resolveStream(
    title: String?,
    artist: String?,
    duration: Long?,
    videoId: String,
    preferredAddonId: String? = null,
  ): AddonStreamResponse? = null
}
