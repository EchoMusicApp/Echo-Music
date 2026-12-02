package echo.music.iad1tya.db.entities

import androidx.room.Entity

@Entity(tableName = "liked_song_acknowledgement", primaryKeys = ["sessionHash", "songId"])
data class LikedSongAcknowledgement(
  val sessionHash: String,
  val songId: String,
  val likeVersion: String,
)
