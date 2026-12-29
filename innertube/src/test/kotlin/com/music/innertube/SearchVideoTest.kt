package com.music.innertube

import com.music.innertube.YouTube.SearchFilter
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.MusicResponsiveListItemRenderer
import com.music.innertube.models.MusicResponsiveListItemRenderer.FlexColumn
import com.music.innertube.models.MusicResponsiveListItemRenderer.FlexColumn.MusicResponsiveListItemFlexColumnRenderer
import com.music.innertube.models.MusicResponsiveListItemRenderer.PlaylistItemData
import com.music.innertube.models.NavigationEndpoint
import com.music.innertube.models.Run
import com.music.innertube.models.Runs
import com.music.innertube.models.SongItem
import com.music.innertube.models.Thumbnail
import com.music.innertube.models.ThumbnailRenderer
import com.music.innertube.models.ThumbnailRenderer.MusicThumbnailRenderer
import com.music.innertube.models.Thumbnails
import com.music.innertube.pages.SearchPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SearchVideoTest {

  @Test
  fun testFilterVideoConstantMatchesExpectedParams() {
    assertEquals("EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D", SearchFilter.FILTER_VIDEO.value)
  }

  @Test
  fun testToYTItemParsesVideoSearchRendererWithoutNetwork() {
    val renderer =
      MusicResponsiveListItemRenderer(
        badges = null,
        fixedColumns = null,
        flexColumns =
          listOf(
            FlexColumn(
              MusicResponsiveListItemFlexColumnRenderer(
                Runs(listOf(Run(text = "Fakira", navigationEndpoint = null))),
              ),
            ),
            FlexColumn(
              MusicResponsiveListItemFlexColumnRenderer(
                Runs(
                  listOf(
                    Run(
                      text = "Sanam",
                      navigationEndpoint =
                        NavigationEndpoint(browseEndpoint = BrowseEndpoint("UC_sanam")),
                    ),
                    Run(text = " • ", navigationEndpoint = null),
                    Run(text = "3:25", navigationEndpoint = null),
                  ),
                ),
              ),
            ),
          ),
        thumbnail =
          ThumbnailRenderer(
            musicThumbnailRenderer =
              MusicThumbnailRenderer(
                thumbnail = Thumbnails(listOf(Thumbnail("https://example.com/thumb.jpg", 544, 544))),
                thumbnailCrop = null,
                thumbnailScale = null,
              ),
            musicAnimatedThumbnailRenderer = null,
            croppedSquareThumbnailRenderer = null,
          ),
        menu = null,
        playlistItemData = PlaylistItemData(playlistSetVideoId = null, videoId = "vid_fakira"),
        overlay = null,
        navigationEndpoint = null,
      )

    val item = SearchPage.toYTItem(renderer) as? SongItem

    assertNotNull(item)
    assertEquals("vid_fakira", item?.id)
    assertEquals("Fakira", item?.title)
    assertEquals("Sanam", item?.artists?.firstOrNull()?.name)
    assertEquals(205, item?.duration)
  }

  @Test
  fun testToYTItemReturnsNullWhenPlaylistAndNavigationMissing() {
    val renderer =
      MusicResponsiveListItemRenderer(
        badges = null,
        fixedColumns = null,
        flexColumns = emptyList(),
        thumbnail = null,
        menu = null,
        playlistItemData = null,
        overlay = null,
        navigationEndpoint = null,
      )

    assertNull(SearchPage.toYTItem(renderer))
  }
}
