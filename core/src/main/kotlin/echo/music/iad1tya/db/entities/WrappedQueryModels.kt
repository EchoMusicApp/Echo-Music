package echo.music.iad1tya.db.entities

import androidx.compose.runtime.Immutable

@Immutable
data class WrappedSongPlaySpan(
  val songId: String,
  val firstPlayedAt: Long,
  val lastPlayedAt: Long,
  val playCount: Int,
  val totalPlayTimeMs: Long,
)

@Immutable
data class WrappedArtistStatsRow(
  val artistId: String,
  val name: String,
  val thumbnailUrl: String? = null,
  val uniqueSongsPlayed: Int,
  val playCount: Int,
  val totalPlayTimeMs: Long,
  val firstPlayedAt: Long,
)

@Immutable
data class WrappedPlaylistStatsRow(
  val playlistId: String,
  val name: String,
  val browseId: String? = null,
  val thumbnailUrl: String? = null,
  val isLocal: Boolean = false,
  val isEditable: Boolean = true,
  val songCount: Int = 0,
  val songsPlayed: Int = 0,
  val playCount: Int = 0,
  val totalPlayTimeMs: Long = 0L,
)

@Immutable
data class WrappedYearSummaryRow(
  val year: Int,
  val totalPlayTimeMs: Long,
  val uniqueSongs: Int,
  val uniqueArtists: Int,
  val totalEvents: Int,
)
