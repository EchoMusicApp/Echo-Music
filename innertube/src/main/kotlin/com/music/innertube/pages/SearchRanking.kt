package com.music.innertube.pages

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import java.text.Normalizer

/** Puts first what a search was for. */
object SearchRanking {
  /** How deep in YouTube's order the result asked for is looked for: further down it is a namesake. */
  private const val LOOK_AT = 10

  private val DECORATION_REGEX =
    Regex(
      "(?i)\\s*[\\(\\[]\\s*(?:feat\\.?|ft\\.?|featuring|official\\s+(?:video|audio|music\\s+video|lyric\\s+video)|audio|video|lyrics?|lyric\\s+video)\\b[^\\)\\]]*[\\)\\]]" +
        "|\\s*-\\s*(?:official\\s+(?:video|audio|music\\s+video|lyric\\s+video)|audio|video|lyric\\s+video)\\s*$",
    )

  /**
   * [items] in YouTube's order, with the result the query names moved to the top: the one whose
   * title is the query ("techno 2026"), else the one whose title (ignoring feat./official tags) is
   * the query, else the one whose title and artists are ("piove lazza"). YouTube sometimes ranks a
   * radio or a video above it. Nothing named: its order is kept.
   */
  fun bestFirst(query: String, items: List<YTItem>): List<YTItem> {
    val wanted = comparable(query)
    if (wanted.isEmpty()) return items
    val wantedTokens = wanted.split(' ').filter { it.isNotEmpty() }.toSet()
    val near = items.take(LOOK_AT)
    val best =
      near.firstOrNull { comparable(it.title) == wanted }
        ?: near.firstOrNull { comparable(stripDecorations(it.title)) == wanted }
        ?: near.firstOrNull { names(wantedTokens, it, stripTitle = false) }
        ?: near.firstOrNull { names(wantedTokens, it, stripTitle = true) }
        ?: return items
    return listOf(best) + items.filter { it !== best }
  }

  /** Whether the query's words are the item's title and some of its artists' names. */
  private fun names(wanted: Set<String>, item: YTItem, stripTitle: Boolean): Boolean {
    val rawTitle = if (stripTitle) stripDecorations(item.title) else item.title
    val title = comparable(rawTitle).split(' ').filter { it.isNotEmpty() }.toSet()
    if (title.isEmpty() || !wanted.containsAll(title)) return false
    val artists =
      when (item) {
        is SongItem -> item.artists.map { it.name }
        is AlbumItem -> item.artists.orEmpty().map { it.name }
        is PlaylistItem -> listOfNotNull(item.author?.name)
        is ArtistItem -> emptyList()
      }
    val left = wanted - title
    return left.isNotEmpty() && artists.flatMap { comparable(it).split(' ') }.toSet().containsAll(left)
  }

  private fun stripDecorations(title: String): String =
    title.replace(DECORATION_REGEX, "").trim()

  /** Letters and digits only, no accents, lower case. */
  fun comparable(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
      .replace(Regex("\\p{M}+"), "")
      .lowercase()
      .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
      .trim()
}
