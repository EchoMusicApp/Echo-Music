package com.music.echo.extensions

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import dagger.hilt.android.qualifiers.ApplicationContext
import echo.music.iad1tya.utils.dataStore
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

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

@Singleton
class ExtensionManager
@Inject
constructor(
  @ApplicationContext private val context: Context,
) {
  /**
   * Addon requests run inside the player's blocking resolve path, so a configured-but-unreachable
   * host must fail fast instead of stacking several default 10s timeouts per base and delaying the
   * YouTube fallback.
   */
  private val httpClient =
    OkHttpClient.Builder()
      .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
      .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
      .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
      .fastFallback(true)
      .dns(
        object : okhttp3.Dns {
          override fun lookup(hostname: String): List<java.net.InetAddress> {
            val system =
              try {
                okhttp3.Dns.SYSTEM.lookup(hostname)
              } catch (e: Exception) {
                emptyList()
              }
            if (hostname.endsWith(".vercel.app", ignoreCase = true)) {
              val vercelIps =
                listOfNotNull(
                  runCatching { java.net.InetAddress.getByName("76.76.21.21") }.getOrNull(),
                  runCatching { java.net.InetAddress.getByName("76.76.21.22") }.getOrNull(),
                )
              return (vercelIps + system).distinct()
            }
            return system.ifEmpty { okhttp3.Dns.SYSTEM.lookup(hostname) }
          }
        },
      )
      .build()
  private val ADDONS_KEY = stringPreferencesKey("extensions_addons_list")
  private val json = Json { ignoreUnknownKeys = true }

    /** Per-host cooldowns for hosts that answered 429/503. */
    private val pacing = AddonPacing(RATE_LIMIT_COOLDOWN_MS)

    /**
     * True while [url]'s host is still pacing requests. A lookup while it is would only extend the
     * pacing window, and the song can play from YouTube at once instead.
     */
    fun isPacing(url: String, now: Long = System.currentTimeMillis()): Boolean =
        pacing.isPacing(pacingHostOf(url), now)

    /** True while any host is pacing, for the callers that only need to explain a fallback. */
    fun isAnyHostPacing(now: Long = System.currentTimeMillis()): Boolean =
        pacing.anyPacing(now)

    /** The host answered 429/503: recorded against that host alone, so it can be skipped for a while. */
    @androidx.annotation.VisibleForTesting
    internal fun noteRateLimit(url: String, code: Int, now: Long = System.currentTimeMillis()) {
        val host = pacingHostOf(url)
        pacing.noteRateLimit(host, now)
        android.util.Log.i("ExtensionManager", "Add-on host is pacing requests (HTTP $code): $host")
    }

    private fun isPacingStatus(code: Int): Boolean = code == 429 || code == 503

  fun sanitizeUrl(url: String): String {
    var u = url.trim()
    if (!u.startsWith("http://") && !u.startsWith("https://")) {
      u = "https://$u"
    }
    u = u.removeSuffix("/")
    if (u.endsWith("/manifest.json", ignoreCase = true)) {
      u = u.substringBeforeLast("/manifest.json")
    }
    return u.removeSuffix("/")
  }

  suspend fun getAddons(): List<AddonEndpoint> {
    val jsonStr = context.dataStore.data.map { it[ADDONS_KEY] }.first() ?: "[]"
    return try {
      json.decodeFromString<List<AddonEndpoint>>(jsonStr).map {
        it.copy(url = sanitizeUrl(it.url))
      }
    } catch (e: Exception) {
      emptyList()
    }
  }

  suspend fun hasEnabledAddons(): Boolean = getAddons().any { it.enabled }

  suspend fun fetchAddonName(baseUrl: String): String? =
    withContext(Dispatchers.IO) {
      try {
        val manifestUrl = "${baseUrl.removeSuffix("/")}/manifest.json"
        val request = Request.Builder().url(manifestUrl).build()
        val response = httpClient.newCall(request).execute()
        response.use { res ->
          val body = res.body?.string()
          if (res.isSuccessful && !body.isNullOrEmpty()) {
            val manifest = json.decodeFromString<AddonManifest>(body)
            if (manifest.name.isNotBlank()) return@withContext manifest.name
          }
        }
      } catch (e: Exception) {
        android.util.Log.w(
          "ExtensionManager",
          "Could not fetch manifest for $baseUrl: ${e.message}",
        )
      }
      null
    }

  suspend fun addAddon(endpoint: AddonEndpoint) {
    val sanitizedUrl = sanitizeUrl(endpoint.url)
    val resolvedName =
      if (endpoint.name.isBlank()) {
        fetchAddonName(sanitizedUrl) ?: "Custom Addon"
      } else {
        endpoint.name
      }
    val current = getAddons().toMutableList()
    current.add(endpoint.copy(name = resolvedName, url = sanitizedUrl))
    context.dataStore.edit {
      it[ADDONS_KEY] = json.encodeToString(current)
    }
  }

  suspend fun toggleAddon(id: String, enabled: Boolean) {
    val current = getAddons().map { if (it.id == id) it.copy(enabled = enabled) else it }
    context.dataStore.edit {
      it[ADDONS_KEY] = json.encodeToString(current)
    }
  }

  suspend fun removeAddon(id: String) {
    val current = getAddons().filter { it.id != id }
    context.dataStore.edit {
      it[ADDONS_KEY] = json.encodeToString(current)
    }
  }

  private fun baseUrlFor(addon: AddonEndpoint): String = sanitizeUrl(addon.url)

  private fun encodeQuery(value: String): String = URLEncoder.encode(value, "UTF-8")

  /**
   * Robust addon-track parsing. The public track id itself is base64url and contains `_`/`-`, so a
   * naive split("_") breaks. Match by addon id prefix.
   */
  private fun findAddonForFullId(
    fullId: String,
    addons: List<AddonEndpoint>,
  ): Pair<AddonEndpoint, String>? {
    if (!fullId.startsWith("addon_")) return null
    val rest = fullId.removePrefix("addon_")
    // Longest addon-id match first so similar prefixes don't collide.
    for (addon in addons.sortedByDescending { it.id.length }) {
      if (rest == addon.id) return addon to ""
      if (rest.startsWith(addon.id + "_")) {
        return addon to rest.removePrefix(addon.id + "_")
      }
    }
    return null
  }

  private fun normalizeForMatch(value: String): String =
    java.text.Normalizer.normalize(value.lowercase(), java.text.Normalizer.Form.NFD)
      .replace(Regex("\\p{M}+"), "")
      .replace(Regex("[\\p{Punct}]"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()

  /**
   * Strict replacement match. The old code returned the first addon result when nothing matched, so
   * track N+1 played track N audio. Now null means "no usable replacement" and the caller falls
   * back to YouTube.
   *
   * Three gates must pass before a catalogue track can replace the requested one:
   * - the base titles (title without version qualifiers/credits) must cover each other, so
   *   catalogue variants such as "Portami" vs "Portami via / Fabrizio Moro" still match;
   * - any version qualifier the request carries ("remix", "live", "instrumental", ...) must also
   *   appear in the candidate, so the plain original is never substituted for a requested remix
   *   (and vice versa is still allowed, just scored lower);
   * - when both sides name an artist, they must share an artist token. Artist agreement is a gate,
   *   not a bonus: this is what stops a same-titled song by a different artist from being matched.
   *
   * Plain substring containment is deliberately not used: "Yes" is a substring of "Yesterday". A
   * token pair matches only when one is a prefix of the other and the shorter is at least
   * [MIN_TOKEN_MATCH_LEN] characters. Duration only breaks ties among otherwise equivalent
   * candidates.
   */
  @androidx.annotation.VisibleForTesting
  internal fun selectBestMatch(
    tracks: List<AddonTrack>,
    title: String,
    artist: String,
    durationMs: Long?,
    requiredTitle: String? = null,
  ): AddonTrack? {
    if (tracks.isEmpty()) return null
    val wantTokens = tokenize(stripCredits(title))
    if (wantTokens.isEmpty()) return null
    val wantQualifiers = wantTokens.filter { it in QUALIFIER_TOKENS }.toSet()
    val artistTokens = tokenize(artist)
    val wantGuests = creditedNames(title, artist, withMainArtist = false)
    val wantNames = creditedNames(title, artist, withMainArtist = true)
    // The words that name the song: a video title often carries the artist and labels
    // ("GUE' PEQUENO CONTA SU DI ME OFFICIAL VIDEO"), which no catalogue title has.
    val wantBase =
      wantTokens
        .filterNot { it in QUALIFIER_TOKENS || it in CREDIT_TOKENS }
        .let { base -> base.filterNot { it in VIDEO_LABEL_TOKENS }.ifEmpty { base } }
        .let { base ->
          base.filterNot { token -> artistTokens.any { tokensMatch(it, token) } }.ifEmpty { base }
        }
    if (wantBase.isEmpty()) return null
    // The song's own name, before a subtitle in brackets: "Calling (Spider-Man: Across the
    // Spider-Verse)" is not the track called like the subtitle.
    val wantCore =
      tokenize(stripCredits(title).replace(Regex("[(\\[][^)\\]]*[)\\]]"), " ")).filter { it in wantBase }
    // Words every candidate must carry, for a search by title alone: a shorter title by the
    // same artist ("Stay" for "Stay With Me") would otherwise pass.
    val requiredTokens =
      requiredTitle
        ?.let {
          tokenize(stripCredits(it)).filterNot { t -> t in QUALIFIER_TOKENS || t in CREDIT_TOKENS }
        }
        .orEmpty()

    var best: AddonTrack? = null
    var bestScore = Int.MIN_VALUE
    for (track in tracks) {
      if (track.id.isBlank() || track.title.isBlank()) continue
      // Guests in brackets ("feat. Caprice") are not part of the song's name: with them, the
      // right song was turned away and a shorter title by the same artist was played.
      val gotTokens = tokenize(stripCredits(track.title))
      if (gotTokens.isEmpty()) continue
      val gotQualifiers = gotTokens.filter { it in QUALIFIER_TOKENS }.toSet()
      val gotBase = gotTokens.filterNot { it in QUALIFIER_TOKENS || it in CREDIT_TOKENS }
      if (gotBase.isEmpty()) continue
      if (!coversAllTokens(gotBase, wantBase)) continue
      // A candidate shorter than the request must still carry most of it: one shared word
      // ("Pequeno" for "Gue Pequeno Conta su di me") is another song.
      val covered = wantBase.count { want -> gotBase.any { tokensMatch(it, want) } }
      if (covered * 10 < wantBase.size * MIN_TITLE_COVERAGE_TENTHS) continue
      val coreCovered = wantCore.count { want -> gotBase.any { tokensMatch(it, want) } }
      if (coreCovered * 10 < wantCore.size * MIN_TITLE_COVERAGE_TENTHS) continue
      if (!requiredTokens.all { want -> gotBase.any { tokensMatch(it, want) } }) continue
      // A qualifier the user asked for must exist in the candidate: a remix
      // request must not be silently served the plain original.
      if (!wantQualifiers.all { wanted -> gotQualifiers.any { tokensMatch(it, wanted) } }) {
        continue
      }
      // And the other way round for another performance: the studio song must not be
      // served as a live, acoustic or sped-up take. A remaster or a radio edit is fine.
      // Read from all the title's words: "club" or "remixed" are not version qualifiers.
      if (
        gotTokens.any { got ->
          got in OTHER_PERFORMANCE_TOKENS && wantTokens.none { tokensMatch(it, got) }
        }
      ) {
        continue
      }
      val artistMatched = artistMatches(artistTokens, tokenize(track.artist))
      // Never substitute a different artist when both sides name one.
      if (artistTokens.isNotEmpty() && !artistMatched) continue
      // Guests tell versions of a title apart ("Immortale" with one guest or another): a
      // candidate naming someone the request does not is another version, when the request
      // also names someone the candidate lacks. Read from all the names on each side, as
      // YouTube may list the guest first and the main artist after it.
      val gotGuests = creditedNames(track.title, track.artist, withMainArtist = false)
      val gotNames = creditedNames(track.title, track.artist, withMainArtist = true)
      fun Set<String>.has(token: String) = any { tokensMatch(it, token) }
      val foreignGuest = gotGuests.any { !wantNames.has(it) }
      val missingName = wantNames.any { !gotNames.has(it) }
      if (foreignGuest && missingName) continue
      val guestsShared = wantGuests.any { gotNames.has(it) } || gotGuests.any { wantNames.has(it) }

      // Exact base agreement is the strongest signal; partial coverage is
      // tolerated for catalogue variants but ranks below it.
      var score =
        if (gotBase == wantBase) 100
        else
          (gotBase.count { got -> wantBase.any { tokensMatch(got, it) } }.toFloat() /
              maxOf(gotBase.size, wantBase.size) * 60)
            .toInt()
      if (artistMatched) score += 60
      if (guestsShared) score += 15
      if (gotQualifiers == wantQualifiers) score += 20
      else if (wantQualifiers.isEmpty()) score -= gotQualifiers.size * 5
      if (durationMs != null && durationMs > 0 && track.duration != null && track.duration > 0) {
        val diffMs = kotlin.math.abs(track.duration * 1000L - durationMs)
        if (diffMs <= 8_000L) score += 10 else if (diffMs <= 20_000L) score += 3
      }
      if (score > bestScore) {
        bestScore = score
        best = track
      }
    }
    return best
  }

  /** [title] without its guests in brackets or after "feat.": "Song (feat. X)" is "Song". */
  private fun stripCredits(title: String): String =
    title
      // "(feat. X - Remix)": the guest goes, the recording it names stays.
      .replace(
        Regex("(?i)\\s*[(\\[](?:feat\\.?|ft\\.?|featuring|with|con|prod\\.?)\\s+([^)\\]]*)[)\\]]")
      ) { credit ->
        val label = credit.groupValues[1].split(Regex("\\s[-–—]\\s"), limit = 2).getOrNull(1).orEmpty()
        val words = tokenize(label)
        if (words.any { it in QUALIFIER_TOKENS || it in OTHER_PERFORMANCE_TOKENS }) " ($label)" else ""
      }
      // Up to a dash or a bracket only: what follows ("- Live") is a rendition of the song.
      .replace(Regex("(?i)\\s+(feat\\.?|ft\\.?|featuring)\\s+[^-–—(\\[]*"), " ")
      .trim()

  /**
   * The names credited on a song: in its title ("feat. X", "(con X)") and its artists, without
   * generic words. Without [withMainArtist], the guests only: the first artist is left out.
   */
  private fun creditedNames(title: String, artist: String, withMainArtist: Boolean): Set<String> {
    val credited =
      Regex("(?i)[(\\[](?:feat\\.?|ft\\.?|featuring|with|con)\\s+([^)\\]]*)[)\\]]")
        .findAll(title)
        .map { it.groupValues[1].split(Regex("\\s[-–—]\\s"), limit = 2).first() } +
        Regex("(?i)\\s(?:feat\\.?|ft\\.?|featuring)\\s+([^-–—(\\[]*)").findAll(title).map {
          it.groupValues[1]
        }
    val artists = artist.split(",", "&", "•", ";", "/", " x ", " X ").map { it.trim() }
    val main = if (withMainArtist) emptyList() else artists.firstOrNull()?.let(::tokenize).orEmpty()
    val listed = if (withMainArtist) artists else artists.drop(1)
    return (credited + listed.asSequence())
      .flatMap { tokenize(it).asSequence() }
      .filter { it.length >= 2 && it !in ARTIST_STOP_TOKENS && it != "e" && it !in main }
      .toSet()
  }

  /** Normalizes then splits a value into matchable word tokens. */
  private fun tokenize(value: String): List<String> =
    normalizeForMatch(value).split(" ").filter { it.isNotBlank() }

  /**
   * True when the requested artist and the catalogue artist share at least one significant token
   * exactly. Generic function/credit markers ("the", "and", "feat", ...) are ignored, otherwise
   * "The Fray" and "The Band" would both match on "the" and a same-titled song by another artist
   * would pass. The remaining tokens keep a 2-character minimum so meaningful short names such as
   * "dj", "mc", "lil" and "los" still match.
   */
  private fun artistMatches(want: List<String>, got: List<String>): Boolean {
    val wantSig = want.filter { it.length >= 2 && it !in ARTIST_STOP_TOKENS }
    val gotSig = got.filter { it.length >= 2 && it !in ARTIST_STOP_TOKENS }
    if (wantSig.isEmpty() || gotSig.isEmpty()) return false
    return wantSig.any { it in gotSig }
  }

  /**
   * True when every token of the shorter list is matched by a token of the longer one. Extra words
   * on the longer side are tolerated so catalogue decorations ("Portami via /") do not prevent a
   * match, but a token of the shorter side with no counterpart does.
   */
  private fun coversAllTokens(shorter: List<String>, longer: List<String>): Boolean {
    if (shorter.isEmpty() || longer.isEmpty()) return false
    val (fewer, more) = if (shorter.size <= longer.size) shorter to longer else longer to shorter
    return fewer.all { token -> more.any { tokensMatch(token, it) } }
  }

  /**
   * Token match: equality, or a short inflection-style prefix ("love" vs "lover", "run" vs
   * "running"). A prefix must be at least [MIN_TOKEN_MATCH_LEN] characters *and* the longer token
   * may exceed it by at most [MAX_PREFIX_SUFFIX_LEN] characters. The length minimum alone was not
   * enough: a three-character prefix like "yes" still matched "yesterday", so the suffix bound is
   * what actually rejects unrelated words.
   */
  private fun tokensMatch(a: String, b: String): Boolean {
    if (a == b) return true
    val shorter = if (a.length <= b.length) a else b
    val longer = if (a.length <= b.length) b else a
    if (shorter.length < MIN_TOKEN_MATCH_LEN) return false
    return longer.startsWith(shorter) && longer.length - shorter.length <= MAX_PREFIX_SUFFIX_LEN
  }

  suspend fun search(query: String): List<SongItem> =
    withContext(Dispatchers.IO) {
      val addons = getAddons().filter { it.enabled }
      val results = mutableListOf<SongItem>()

      for (addon in addons) {
        try {
          val baseUrl = baseUrlFor(addon)
          // A host that asked to be left alone is skipped on its own; the other add-ons still run.
          if (isPacing(baseUrl)) continue
          val searchUrl = "${baseUrl.removeSuffix("/")}/search?q=${encodeQuery(query)}"
          val request = Request.Builder().url(searchUrl).build()
          httpClient.newCall(request).execute().use { response ->
            // Before the body read: a read that throws must not lose the fact that the host asked
            // for a cooldown.
            if (isPacingStatus(response.code)) noteRateLimit(searchUrl, response.code)
            val body = response.body?.string()

            if (response.isSuccessful && !body.isNullOrEmpty()) {
              val addonResponse: AddonSearchResponse = json.decodeFromString(body)
              val addonResults = addonResponse.tracks
              results.addAll(
                addonResults.map {
                  SongItem(
                    id = "addon_${addon.id}_${it.id}",
                    title = it.title,
                    artists = listOf(Artist(name = it.artist, id = null)),
                    thumbnail = it.artworkURL ?: it.albumArtworkURL ?: "",
                    duration = it.duration,
                  )
                },
              )
            }
          }
        } catch (e: Exception) {
          e.printStackTrace()
        }
      }
      results
    }

  suspend fun getStreamUrl(fullId: String): String? =
    withContext(Dispatchers.IO) {
      // fullId format: addon_{addonId}_{trackId}; trackId itself may contain "_".
      val addons = getAddons().filter { it.enabled }
      val (addon, trackId) = findAddonForFullId(fullId, addons) ?: return@withContext null
      if (trackId.isBlank()) return@withContext null

      try {
        val baseUrl = baseUrlFor(addon)
        if (isPacing(baseUrl)) return@withContext null
        // BitChord contract is /stream/:id (path param), not /stream?id=.
        // Encoded as a single path segment so ? # / in ids can't split the URL.
        val streamUrlReq =
          "${baseUrl.removeSuffix("/")}/stream/${Uri.encode(trackId)}?quality=LOSSLESS"
        val request = Request.Builder().url(streamUrlReq).build()
        httpClient.newCall(request).execute().use { response ->
          if (isPacingStatus(response.code)) noteRateLimit(streamUrlReq, response.code)
          val body = response.body?.string()

          if (response.isSuccessful && !body.isNullOrEmpty()) {
            val streamRes: AddonStreamResponse = json.decodeFromString(body)
            return@withContext streamRes.url
          }
        }
      } catch (e: Exception) {
        e.printStackTrace()
      }
      null
    }

  private fun cleanTitleForSearch(title: String): String {
    return title
      .replace(Regex("(?i)\\s*\\((feat\\.|ft\\.|featuring)\\s+[^)]+\\)"), "")
      .replace(Regex("(?i)\\s*\\[(feat\\.|ft\\.|featuring)\\s+[^]]+\\]"), "")
      .replace(
        Regex(
          "(?i)\\s*-\\s*(official\\s+video|official\\s+audio|audio|video|lyric\\s+video)",
          RegexOption.IGNORE_CASE,
        ),
        "",
      )
      .replace(
        Regex(
          "(?i)\\s*\\((official\\s+video|official\\s+audio|audio|video|lyrics?)\\)",
          RegexOption.IGNORE_CASE,
        ),
        "",
      )
      .replace(
        Regex(
          "(?i)\\s*\\[(official\\s+video|official\\s+audio|audio|video|lyrics?)\\]",
          RegexOption.IGNORE_CASE,
        ),
        "",
      )
      // Credits and video labels in brackets ("(con Guè)", "(prod. X)", "(Visual)"):
      // with them the addon's search answers with unrelated songs.
      .replace(Regex("(?i)\\s*[(\\[](con|with|prod\\.?|produced\\s+by)\\s+[^)\\]]+[)\\]]"), "")
      .replace(
        Regex(
          "(?i)\\s*[(\\[](official\\s+)?(music\\s+)?(visual|visuali[sz]er|videoclip|video\\s*clip|lyrics?\\s+video|testo)[)\\]]",
        ),
        "",
      )
      .trim()
  }

  /**
   * Title and artist of an upload titled "Artist - Title", such as a fan upload under its channel's
   * name: the channel is not the artist, so matching it as given always fails.
   */
  private fun uploadIdentity(title: String): Pair<String, String>? {
    val parts = cleanTitleForSearch(title).split(Regex("\\s+[-–—]\\s+"), limit = 2)
    if (parts.size != 2) return null
    val left = parts[0].trim()
    val right = parts[1].trim()
    if (left.isEmpty() || right.isEmpty()) return null
    return right to left
  }

  /**
   * Resolves a playable add-on stream for the requested track.
   *
   * When [preferredAddonId] identifies an enabled provider, only that provider is queried. A
   * missing or disabled preferred provider is treated as Automatic and searches all enabled
   * providers. A miss returns null rather than silently selecting a different source.
   */
  suspend fun resolveStream(
    title: String?,
    artist: String?,
    duration: Long?,
    videoId: String,
    preferredAddonId: String? = null,
  ): AddonStreamResponse? =
    withContext(Dispatchers.IO) {
      val addons = getAddons().filter { it.enabled }
      val preferredAddon = addons.firstOrNull { it.id == preferredAddonId }
      val selectedAddons = if (preferredAddon == null) addons else listOf(preferredAddon)
      if (selectedAddons.isEmpty()) return@withContext null

      if (videoId.startsWith("addon_")) {
        val directMatch = findAddonForFullId(videoId, selectedAddons)
        if (directMatch != null && directMatch.second.isNotBlank()) {
          val (targetAddon, trackId) = directMatch
          val streamUrlReq =
            "${baseUrlFor(targetAddon).removeSuffix("/")}/stream/${Uri.encode(trackId)}?quality=LOSSLESS"
          return@withContext fetchStream(streamUrlReq)
        } else if (preferredAddonId == null) {
          return@withContext null
        }
        // When another provider is explicitly selected, the original add-on
        // ID cannot be reused. Continue below and match the queue metadata.
      }

      if (title == null || artist == null) return@withContext null

      // Who and what to look for: the song as given, then, for an upload titled
      // "Artist - Title" under someone else's channel, the two halves of its title.
      val identities = buildList {
        add(title to artist)
        uploadIdentity(title)?.let { if (it !in this) add(it) }
      }
      val titleOnlyQueries = mutableSetOf<String>()
      val candidates = buildList {
        for ((wantTitle, wantArtist) in identities) {
          val cleanTitle = cleanTitleForSearch(wantTitle)
          val primaryArtist =
            wantArtist.split(",", "&", "•", ";", "/").firstOrNull()?.trim() ?: wantArtist
          val q1 = "$cleanTitle $primaryArtist".trim()
          add(Triple(q1, wantTitle, wantArtist))
          val q2 = "$wantTitle $wantArtist".trim()
          if (q2 != q1) add(Triple(q2, wantTitle, wantArtist))
        }
        // Last, the title alone: the addon's search sometimes answers title and artist with
        // unrelated songs and finds the song from its title. The artist is still checked.
        for ((wantTitle, wantArtist) in identities) {
          val q3 = cleanTitleForSearch(wantTitle).trim()
          if (q3.isNotEmpty() && none { it.first == q3 }) {
            add(Triple(q3, wantTitle, wantArtist))
            titleOnlyQueries.add(q3)
          }
        }
      }

      for (addon in selectedAddons) {
        val baseUrl = baseUrlFor(addon)
        // One add-on pacing must not stop the next one from answering.
        if (isPacing(baseUrl)) continue
        // BitChord source prefixes can fail independently. Preserve its
        // root-provider retry behavior for both automatic and manual picks.
        val searchBases = buildList {
          add(baseUrl)
          val hostRoot = stripSourcePrefix(baseUrl)
          if (hostRoot != null) {
            BASE_ALTERNATIVES.forEach { alternative ->
              val candidate = hostRoot + alternative
              if (candidate != baseUrl && candidate !in this) add(candidate)
            }
          }
        }

        for (searchBase in searchBases) {
          if (isPacing(searchBase)) continue
          var match: AddonTrack? = null
          for ((query, wantTitle, wantArtist) in candidates) {
            android.util.Log.d("ExtensionManager", "Searching add-on $searchBase for $query")
            val searchUrl = "${searchBase.removeSuffix("/")}/search?q=${encodeQuery(query)}"
            val searchResponse =
              try {
                httpClient.newCall(Request.Builder().url(searchUrl).build()).execute()
              } catch (e: Exception) {
                if (isHostUnreachable(e)) {
                  android.util.Log.e(
                    "ExtensionManager",
                    "Add-on connection failed for $searchBase",
                    e,
                  )
                  break
                }
                android.util.Log.e(
                  "ExtensionManager",
                  "Add-on search request failed for $searchBase",
                  e,
                )
                continue
              }

            val currentMatch =
              try {
                searchResponse.use { response ->
                  if (isPacingStatus(response.code)) noteRateLimit(searchUrl, response.code)
                  val body = response.body?.string()
                  if (!response.isSuccessful || body.isNullOrEmpty()) {
                    android.util.Log.e(
                      "ExtensionManager",
                      "Search failed: ${response.code} from $searchBase",
                    )
                    null
                  } else {
                    selectBestMatch(
                      json.decodeFromString<AddonSearchResponse>(body).tracks,
                      wantTitle,
                      wantArtist,
                      duration,
                      requiredTitle = query.takeIf { it in titleOnlyQueries },
                    )
                  }
                }
              } catch (e: Exception) {
                android.util.Log.e("ExtensionManager", "Add-on response failed for $searchBase", e)
                null
              }

            // This base asked for a cooldown: stop asking it, and let the next base or add-on try.
            if (isPacing(searchBase)) break

            if (currentMatch != null) {
              match = currentMatch
              break
            }
          }

          val matchedTrack = match
          if (matchedTrack == null) {
            android.util.Log.e(
              "ExtensionManager",
              "No reliable add-on match for $title - $artist on $searchBase",
            )
            continue
          }
          android.util.Log.d(
            "ExtensionManager",
            "Matched track: ${matchedTrack.title} by ${matchedTrack.artist}. Fetching stream...",
          )
          val streamUrlReq =
            "${searchBase.removeSuffix("/")}/stream/${Uri.encode(matchedTrack.id)}?quality=LOSSLESS"
          val streamData = fetchStream(streamUrlReq)
          if (streamData != null) return@withContext streamData
        }
      }
      null
    }

  private fun fetchStream(url: String): AddonStreamResponse? {
    // The one place every stream request goes through, so a host that asked for a cooldown is not
    // asked again by a path that skipped the check above it.
    if (isPacing(url)) return null
    return try {
      httpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
        if (isPacingStatus(response.code)) noteRateLimit(url, response.code)
        val body = response.body?.string()
        if (response.isSuccessful && !body.isNullOrEmpty()) {
          json.decodeFromString<AddonStreamResponse>(body)
        } else {
          android.util.Log.e(
            "ExtensionManager",
            "Stream request failed: ${response.code} ${response.message}",
          )
          null
        }
      }
    } catch (e: Exception) {
      android.util.Log.e("ExtensionManager", "Add-on stream request failed", e)
      null
    }
  }

  /**
   * True when [e], thrown by `Call.execute()`, means the host itself could not be reached (DNS,
   * refused, no route, connect timeout). Only these apply to every base on the same host; read
   * timeouts, TLS and protocol errors come from a reachable server and may not affect the other
   * prefixes.
   */
  private fun isHostUnreachable(e: Exception): Boolean =
    when (e) {
      is java.net.UnknownHostException,
      is java.net.ConnectException,
      is java.net.NoRouteToHostException -> true
      // OkHttp reports a connect timeout as SocketTimeoutException("connect timed out"),
      // the same type as a read timeout, so tell them apart by message.
      is java.net.SocketTimeoutException ->
        e.message?.contains("connect", ignoreCase = true) == true
      else -> false
    }

  /**
   * Removes a trailing BitChord source prefix ("/a", "/b", "/c") from a base URL.
   *
   * Only the last path segment is considered: a plain substring search would also match inside the
   * scheme ("https://host" contains "/a" in "//a…"), which truncated the URL to "https:/" and
   * produced unusable candidates.
   */
  private fun stripSourcePrefix(baseUrl: String): String? {
    val trimmed = baseUrl.removeSuffix("/")
    val lastSlash = trimmed.lastIndexOf('/')
    if (lastSlash < 0) return null
    val schemeEnd = trimmed.indexOf("://")
    // Do not treat the scheme separator as a path segment boundary.
    if (schemeEnd >= 0 && lastSlash <= schemeEnd + 2) return null
    val lastSegment = trimmed.substring(lastSlash + 1)
    return if (SOURCE_PREFIXES.contains(lastSegment)) {
      trimmed.substring(0, lastSlash)
    } else {
      null
    }
  }

  private companion object {
    /** How long the add-on host is left alone after it answered 429/503. */
    const val RATE_LIMIT_COOLDOWN_MS = 2 * 60_000L

    /** Isolated BitChord source prefixes tried when the configured one fails. */
    val BASE_ALTERNATIVES = listOf("", "/c", "/a")
    val SOURCE_PREFIXES = setOf("a", "b", "c")
    /** Shortest token pair accepted as a title match, so "yes" != "yesterday". */
    const val MIN_TOKEN_MATCH_LEN = 3

    /**
     * Longest suffix a longer token may have over a shorter prefix token for the pair to still
     * count as the same word ("love"/"lover" = 1, "run"/"running" = 4). Bounds "yes" vs "yesterday"
     * (6) out.
     */
    const val MAX_PREFIX_SUFFIX_LEN = 4

    /**
     * Tokens that describe a specific rendition of a song. Unless the user requested the same
     * qualifier, a candidate carrying it is not the same audio, so the request must not be
     * satisfied by a different version.
     */
    val QUALIFIER_TOKENS =
      setOf(
        "remix",
        "rmx",
        "remaster",
        "remastered",
        "live",
        "instrumental",
        "acoustic",
        "extended",
        "radio",
        "edit",
        "demo",
        "deluxe",
        "version",
        "sped",
        "slowed",
        "reverb",
        "cover",
        "karaoke",
        "mix",
        "unplugged",
      )

    /** Qualifiers of a different performance or arrangement than the song itself. */
    val OTHER_PERFORMANCE_TOKENS =
      setOf(
        "remix",
        "remixed",
        "rmx",
        "rework",
        "bootleg",
        "club",
        "live",
        "instrumental",
        "acoustic",
        "extended",
        "demo",
        "sped",
        "slowed",
        "reverb",
        "cover",
        "karaoke",
        "unplugged",
        "nightcore",
      )

    /** Labels of a video's title that do not name the song. */
    val VIDEO_LABEL_TOKENS =
      setOf(
        "official",
        "video",
        "audio",
        "lyric",
        "lyrics",
        "visualizer",
        "visualiser",
        "videoclip",
        "clip",
        "mv",
        "hd",
        "hq",
        "4k",
        "testo",
        "ufficiale",
      )

    /** Share of the requested title, in tenths, a shorter candidate must carry. */
    const val MIN_TITLE_COVERAGE_TENTHS = 6

    /** Credit markers that decorate a title without changing the song. */
    val CREDIT_TOKENS = setOf("feat", "ft", "featuring", "prod")

    /**
     * Tokens that are too generic to prove two artists are the same. Excluded from the artist gate
     * so "The Fray" cannot match "The Band" on "the".
     */
    val ARTIST_STOP_TOKENS =
      setOf("the", "and", "of", "with", "feat", "ft", "featuring", "prod", "vs")
  }
}
