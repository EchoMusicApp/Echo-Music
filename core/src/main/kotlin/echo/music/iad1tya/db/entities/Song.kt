package echo.music.iad1tya.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.Embedded
import androidx.room.Junction
import androidx.room.Relation

@Immutable
data class Song
@JvmOverloads
constructor(
  @Embedded val song: SongEntity,
  @Relation(
    entity = ArtistEntity::class,
    entityColumn = "id",
    parentColumn = "id",
    associateBy =
      Junction(
        value = SortedSongArtistMap::class,
        parentColumn = "songId",
        entityColumn = "artistId",
      ),
  )
  val artists: List<ArtistEntity>,
  @Relation(
    entity = AlbumEntity::class,
    entityColumn = "id",
    parentColumn = "id",
    associateBy =
      Junction(
        value = SongAlbumMap::class,
        parentColumn = "songId",
        entityColumn = "albumId",
      ),
  )
  val album: AlbumEntity? = null,
  @Relation(parentColumn = "id", entityColumn = "id") val format: FormatEntity? = null,
) : LocalItem() {
  override val id: String
    get() = song.id

  override val title: String
    get() = song.title

  override val thumbnailUrl: String?
    get() {
      if (song.isLocal) {
        val mediaStoreAlbumId = song.albumId?.removePrefix("LOCAL_ALBUM_")?.toLongOrNull()
        if (mediaStoreAlbumId != null && mediaStoreAlbumId > 0) {
          return "content://media/external/audio/albumart/$mediaStoreAlbumId"
        }
        return song.thumbnailUrl ?: song.id
      }
      return song.thumbnailUrl
    }

  val romanizeLyrics: Boolean
    get() = song.romanizeLyrics

  /**
   * A row saved before the song's metadata was known, as a download does when it starts before the
   * song is in the library: no artists, artwork or duration, and the title a stand-in. It shows as
   * "Unknown 0:00" until real metadata replaces it.
   */
  val isMetadataPlaceholder: Boolean
    get() = !song.isLocal && artists.isEmpty() && song.thumbnailUrl == null && song.duration <= 0

  /**
   * Not a local file and still missing artists, artwork or duration, such as a placeholder that
   * metadata only partly filled in, so later metadata can fill in the rest.
   */
  val isMissingMetadata: Boolean
    get() = !song.isLocal && (artists.isEmpty() || song.thumbnailUrl == null || song.duration <= 0)
}
