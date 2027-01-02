package com.music.echo.utils

import java.time.LocalDateTime

/**
 * Decides whether a library sync may un-mark the stored entries its fetch did not return.
 *
 * A fetch can come back short without failing: `completed()` stops at its request cap, on a repeated
 * continuation token, or after two empty pages, and the pages it does return can parse to fewer
 * items than the collection holds. Un-marking on such a fetch empties a library that is still intact
 * on YouTube, which is #1208: signed in, library fine on music.youtube.com, wiped in the app.
 *
 * The saved-playlists sync already refuses to remove anything when its fetch returns nothing. This
 * is that rule made explicit, applied to every collection, and extended to a fetch that stopped
 * early or came back with too little of the collection to be believed.
 */
object LibrarySyncPolicy {
  /** Below this many stored entries a small fetch is plausible, so the fraction rule does not apply. */
  const val FRACTION_RULE_MIN_LOCAL = 20

  /** A complete fetch has to keep at least this share of the stored entries to be believed. */
  const val MIN_KEPT_FRACTION = 0.5

  enum class Decision {
    /** A complete, believable fetch, so entries it does not contain were removed on YouTube. */
    Allow,

    /** Nothing is stored and nothing was fetched, so there is nothing to remove. */
    NothingStored,

    /** The fetch returned nothing. */
    EmptyFetch,

    /** The fetch stopped before the collection ended. */
    TruncatedFetch,

    /** Complete but far smaller than what is stored: seen once, so it needs a second pass. */
    NeedsConfirmation,

    /** The same short fetch came back twice, so it is the collection rather than a bad page. */
    Confirmed,
  }

  /**
   * @param fetched entries the fetch returned
   * @param truncated whether the fetch stopped before the collection ended
   * @param local entries stored with the flag this sync maintains
   * @param previousFetched what the last pass over this collection fetched, or null for the first
   */
  fun decide(fetched: Int, truncated: Boolean, local: Int, previousFetched: Int?): Decision =
    when {
      fetched <= 0 && local <= 0 -> Decision.NothingStored
      fetched <= 0 -> Decision.EmptyFetch
      truncated -> Decision.TruncatedFetch
      local < FRACTION_RULE_MIN_LOCAL || fetched >= local * MIN_KEPT_FRACTION -> Decision.Allow
      previousFetched != null && fetched >= previousFetched -> Decision.Confirmed
      else -> Decision.NeedsConfirmation
    }

  fun mayRemove(decision: Decision): Boolean =
    decision == Decision.Allow ||
      decision == Decision.Confirmed ||
      decision == Decision.NothingStored

  /** One line for the release log: a skipped removal pass should never be invisible. */
  fun reason(decision: Decision, fetched: Int, local: Int): String =
    when (decision) {
      Decision.Allow -> "removing entries missing from a complete fetch of $fetched of $local"
      Decision.NothingStored -> "nothing stored and nothing fetched"
      Decision.Confirmed -> "removing entries missing from a fetch of $fetched of $local, seen twice"
      Decision.EmptyFetch -> "fetch returned nothing, keeping all $local stored entries"
      Decision.TruncatedFetch -> "fetch stopped early at $fetched of $local, keeping stored entries"
      Decision.NeedsConfirmation ->
        "fetch returned $fetched of $local, too few to trust on one pass, keeping stored entries"
    }
}

/**
 * Remembers what the last believable fetch of each collection returned.
 *
 * Only a pass that was allowed or that asked for confirmation is worth remembering. An empty or
 * truncated fetch clears the record instead of storing its count: otherwise a later short fetch
 * would compare against zero, count as confirmed, and remove the library on the strength of one
 * empty answer followed by one short one.
 */
internal class LibrarySyncHistory {
  private val lastEligible = mutableMapOf<String, Int>()

  fun previous(collection: String): Int? = lastEligible[collection]

  fun record(collection: String, decision: LibrarySyncPolicy.Decision, fetched: Int) {
    when (decision) {
      LibrarySyncPolicy.Decision.EmptyFetch,
      LibrarySyncPolicy.Decision.TruncatedFetch -> lastEligible.remove(collection)
      else -> lastEligible[collection] = fetched
    }
  }
}

/**
 * What a liked-songs sync does with one stored song that its fetch did not return.
 *
 * A like made since the last full sync is still only on the phone, so it is uploaded whether or not
 * the fetch can be trusted. Skipping that upload on a refused pass is what loses the like: the pass
 * then moves the sync watermark, the next accepted fetch reads the like as an old one that YouTube
 * no longer has, and removes it locally. Removing is only for a like that already reached YouTube
 * and is missing from a fetch worth trusting.
 */
internal enum class PendingLikeAction {
  /** Upload the like to YouTube; it has not reached the account yet. */
  Upload,

  /** Drop the like locally: it is on YouTube and a trusted fetch did not return it. */
  Remove,

  /** Leave the song alone: the fetch cannot be trusted to say it was removed. */
  Keep,
}

internal fun pendingLikeAction(pendingUpload: Boolean, mayRemove: Boolean): PendingLikeAction =
  when {
    pendingUpload -> PendingLikeAction.Upload
    mayRemove -> PendingLikeAction.Remove
    else -> PendingLikeAction.Keep
  }

/**
 * Whether a liked-songs pass may move the full-sync watermark.
 *
 * Only a pass that could be trusted and uploaded every pending like may move it. A refused pass that
 * moved the watermark would turn a like whose upload it skipped into an old like, and the next
 * accepted fetch would then remove it locally.
 */
internal fun likedSongsPassCompleted(passTrusted: Boolean, allLikesPushed: Boolean): Boolean =
  passTrusted && allLikesPushed

/**
 * The liked date a fetched song carries after a pass.
 *
 * A trusted pass stamps the fetch's own order, which is what keeps the liked list in YouTube's order.
 * A refused pass leaves the stored date alone: stamping it would give a song the user unlikes on
 * YouTube afterwards a date newer than the watermark, and the next pass would read it as a like made
 * on the phone and upload it again, putting back a song the user removed.
 *
 * A song the first pass sees, and so has no stored date, falls back to the watermark on a refused
 * pass. Leaving it null is not enough: a null date counts as a pending like, and the song would be
 * uploaded back for the same reason.
 */
internal fun likedDateAfterPass(
  current: LocalDateTime?,
  fetchOrderStamp: LocalDateTime,
  passTrusted: Boolean,
  watermark: LocalDateTime? = null,
): LocalDateTime? = if (passTrusted) fetchOrderStamp else current ?: watermark
