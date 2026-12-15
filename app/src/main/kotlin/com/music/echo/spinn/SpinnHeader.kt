package echo.music.iad1tya.spinn

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.R

/** State shared between the Library header's filter button and the Library screen. */
object SpinnLibraryState {
  /** False: the dashboard of four cards. True: every playlist and collection, with sorting. */
  var showAll by mutableStateOf(false)
}

/** Title bar of Home ("Spinn" with its mark) and Library. */
@Composable
fun SpinnHeader(
  isLibrary: Boolean,
  onSearch: () -> Unit,
  onHistory: (() -> Unit)?,
  onProfile: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
    if (!isLibrary) {
      Image(
        painter = painterResource(R.drawable.ic_launcher_nobg),
        contentDescription = null,
        modifier = Modifier.size(34.dp),
      )
      Spacer(Modifier.width(8.dp))
    }
    Text(
      text = if (isLibrary) "Library" else "Spinn",
      style = MaterialTheme.typography.headlineMedium,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      modifier = Modifier.weight(1f),
    )
    IconButton(onClick = onSearch) { Icon(Icons.Rounded.Search, contentDescription = "Search") }
    if (isLibrary) {
      IconButton(onClick = { SpinnLibraryState.showAll = !SpinnLibraryState.showAll }) {
        Icon(
          Icons.Rounded.Tune,
          contentDescription = "All collections",
          tint =
            if (SpinnLibraryState.showAll) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
        )
      }
    } else {
      if (onHistory != null) {
        IconButton(onClick = onHistory) { Icon(Icons.Rounded.History, contentDescription = "History") }
      }
      SpinnAvatar(size = 36.dp, onClick = onProfile, modifier = Modifier.padding(start = 4.dp))
    }
  }
}
