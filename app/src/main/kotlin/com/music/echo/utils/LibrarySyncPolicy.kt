package com.music.echo.utils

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
      fetched <= 0 -> Decision.EmptyFetch
      truncated -> Decision.TruncatedFetch
      local < FRACTION_RULE_MIN_LOCAL || fetched >= local * MIN_KEPT_FRACTION -> Decision.Allow
      previousFetched != null && fetched >= previousFetched -> Decision.Confirmed
      else -> Decision.NeedsConfirmation
    }

  fun mayRemove(decision: Decision): Boolean =
    decision == Decision.Allow || decision == Decision.Confirmed

  /** One line for the release log: a skipped removal pass should never be invisible. */
  fun reason(decision: Decision, fetched: Int, local: Int): String =
    when (decision) {
      Decision.Allow -> "removing entries missing from a complete fetch of $fetched of $local"
      Decision.Confirmed -> "removing entries missing from a fetch of $fetched of $local, seen twice"
      Decision.EmptyFetch -> "fetch returned nothing, keeping all $local stored entries"
      Decision.TruncatedFetch -> "fetch stopped early at $fetched of $local, keeping stored entries"
      Decision.NeedsConfirmation ->
        "fetch returned $fetched of $local, too few to trust on one pass, keeping stored entries"
    }
}
