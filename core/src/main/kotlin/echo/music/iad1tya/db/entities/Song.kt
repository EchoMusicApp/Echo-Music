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
   * Still titled with the stand-in a row gets before its metadata is known, as a download does when
   * it starts before the song is in the library. Only this title is replaced by real metadata; any
   * other, such as one the user edited, stays.
   */
  val hasPlaceholderTitle: Boolean
    get() = !song.isLocal && (song.title.isBlank() || song.title == SongEntity.PLACEHOLDER_TITLE)

  /**
   * Not a local file and still missing artists, artwork or duration, or still titled with the
   * stand-in, such as a placeholder that metadata or playback only partly filled in, so later
   * metadata can fill in the rest.
   */
  val isMissingMetadata: Boolean
    get() =
      !song.isLocal &&
        (artists.isEmpty() ||
          song.thumbnailUrl == null ||
          song.duration <= 0 ||
          hasPlaceholderTitle)
}
