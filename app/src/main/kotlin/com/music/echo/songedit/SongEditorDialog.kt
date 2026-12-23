package com.music.echo.songedit

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import echo.music.iad1tya.R
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.entities.LyricsEntity
import echo.music.iad1tya.db.entities.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Rich song metadata, cover art, and local lyrics editor adapted from Mochy's songedit flow,
 * styled to match Echo Music's Material 3 dialogs.
 */
@Composable
fun SongEditorDialog(
  song: Song,
  database: MusicDatabase,
  onDismiss: () -> Unit,
  onSaved: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var title by remember(song.id) { mutableStateOf(song.song.title) }
  var artist by remember(song.id) { mutableStateOf(song.artists.firstOrNull()?.name.orEmpty()) }
  var album by remember(song.id) { mutableStateOf(song.song.albumName.orEmpty()) }
  var yearText by remember(song.id) { mutableStateOf(song.song.year?.toString().orEmpty()) }
  var lyricsOffsetText by remember(song.id) { mutableStateOf(song.song.lyricsOffset.toString()) }
  var coverUrl by remember(song.id) { mutableStateOf(song.song.thumbnailUrl.orEmpty()) }
  var pickedCoverUri by remember(song.id) { mutableStateOf<Uri?>(null) }
  var customLyrics by remember(song.id) { mutableStateOf("") }
  var lyricsLoaded by remember(song.id) { mutableStateOf(false) }
  var pickedLyricsInfo by remember(song.id) { mutableStateOf<String?>(null) }
  var isSaving by remember { mutableStateOf(false) }

  LaunchedEffect(song.id) {
    val existing = database.lyrics(song.id).firstOrNull()
    if (existing != null && existing.lyrics != LyricsEntity.LYRICS_NOT_FOUND) {
      customLyrics = existing.lyrics
    }
    lyricsLoaded = true
  }

  val coverPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        pickedCoverUri = uri
      }
    }

  val lyricsPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        scope.launch {
          val picked = LyricsFileReader.read(context, uri)
          if (picked != null) {
            customLyrics = picked.text
            pickedLyricsInfo = "Loaded ${picked.fileName} (${picked.lineCount} lines)"
          } else {
            Toast.makeText(
                context,
                "Could not read lyrics file (use .lrc, .srt, .vtt, .ttml, or .txt)",
                Toast.LENGTH_SHORT,
              )
              .show()
          }
        }
      }
    }

  AlertDialog(
    onDismissRequest = { if (!isSaving) onDismiss() },
    icon = { Icon(painter = painterResource(R.drawable.edit), contentDescription = null) },
    title = { Text(stringResource(R.string.edit_song)) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier.size(72.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable {
                  coverPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                  )
                },
            contentAlignment = Alignment.Center,
          ) {
            AsyncImage(
              model = pickedCoverUri ?: coverUrl.ifBlank { null },
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier.matchParentSize(),
            )
          }
          Spacer(modifier = Modifier.width(12.dp))
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Artwork",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
            FilledTonalButton(
              onClick = {
                coverPicker.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
              },
            ) {
              Text("Pick cover image")
            }
          }
        }

        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text(stringResource(R.string.song_title)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = artist,
          onValueChange = { artist = it },
          label = { Text(stringResource(R.string.artist_name)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = album,
            onValueChange = { album = it },
            label = { Text("Album") },
            singleLine = true,
            modifier = Modifier.weight(1.4f),
          )
          OutlinedTextField(
            value = yearText,
            onValueChange = { yearText = it.filter { ch -> ch.isDigit() }.take(4) },
            label = { Text("Year") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(0.8f),
          )
        }
        OutlinedTextField(
          value = coverUrl,
          onValueChange = {
            coverUrl = it
            pickedCoverUri = null
          },
          label = { Text("Cover URL (optional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = lyricsOffsetText,
          onValueChange = { ch ->
            if (ch.isEmpty() || ch == "-" || ch.toIntOrNull() != null) lyricsOffsetText = ch
          },
          label = { Text("Lyrics offset (ms)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.fillMaxWidth(),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Custom Lyrics",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
          )
          OutlinedButton(
            onClick = {
              lyricsPicker.launch(arrayOf("text/*", "application/ttml+xml", "application/octet-stream"))
            },
          ) {
            Text("Import .lrc / .srt")
          }
        }
        if (pickedLyricsInfo != null) {
          Text(
            text = pickedLyricsInfo!!,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        OutlinedTextField(
          value = if (lyricsLoaded) customLyrics else "Loading...",
          onValueChange = { customLyrics = it },
          enabled = lyricsLoaded,
          label = { Text("Lyrics (LRC or plain text)") },
          minLines = 3,
          maxLines = 6,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        enabled = !isSaving,
        onClick = {
          isSaving = true
          scope.launch {
            val savedCover =
              pickedCoverUri?.let { SongCoverFiles.save(context, song.id, it) }
                ?: coverUrl.trim().ifBlank { song.song.thumbnailUrl }
            val parsedYear = yearText.trim().toIntOrNull()
            val parsedOffset = lyricsOffsetText.trim().toIntOrNull() ?: song.song.lyricsOffset
            val newTitle = title.trim().ifBlank { song.song.title }
            val newAlbum = album.trim().ifBlank { null }
            val newArtist = artist.trim()
            val trimmedLyrics = customLyrics.trim()

            withContext(Dispatchers.IO) {
              database.query {
                update(
                  song.song.copy(
                    title = newTitle,
                    thumbnailUrl = savedCover,
                    albumName = newAlbum,
                    year = parsedYear,
                    lyricsOffset = parsedOffset,
                  ),
                )
                val firstArtist = song.artists.firstOrNull()
                if (firstArtist != null && newArtist.isNotEmpty() && newArtist != firstArtist.name) {
                  update(firstArtist.copy(name = newArtist))
                }
                if (trimmedLyrics.isNotEmpty()) {
                  upsert(
                    LyricsEntity(
                      id = song.id,
                      lyrics = trimmedLyrics,
                      provider = "Custom",
                    ),
                  )
                }
              }
              if (pickedCoverUri != null) {
                SongCoverFiles.deleteStale(context, song.id, savedCover)
              }
            }
            isSaving = false
            onSaved()
          }
        },
      ) {
        Text(if (isSaving) "Saving..." else "Save")
      }
    },
    dismissButton = {
      TextButton(enabled = !isSaving, onClick = onDismiss) {
        Text(stringResource(android.R.string.cancel))
      }
    },
  )
}
