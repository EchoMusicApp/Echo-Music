package com.music.echo.extensions

import java.util.concurrent.ConcurrentHashMap

/**
 * The cooldown that keeps a host which answered 429/503 out of the next requests.
 *
 * The record is per host. One add-on asking to be left alone must not pause a healthy provider, and
 * an add-on's alternative bases can sit on different hosts, so the unit is the host the request went
 * to and not the add-on.
 */
internal class AddonPacing(
  private val cooldownMs: Long,
  private val clock: () -> Long = System::currentTimeMillis,
) {
  private val lastRateLimitAt = ConcurrentHashMap<String, Long>()

  /** True while [host] is still inside the cooldown it asked for. */
  fun isPacing(host: String, now: Long = clock()): Boolean {
    val at = lastRateLimitAt[host] ?: return false
    return now - at < cooldownMs
  }

  /** [host] answered 429/503: leave it alone until the cooldown runs out. */
  fun noteRateLimit(host: String, now: Long = clock()) {
    lastRateLimitAt[host] = now
  }

  /** True while any host is pacing, for the callers that only need to say why nothing was tried. */
  fun anyPacing(now: Long = clock()): Boolean = lastRateLimitAt.keys.any { isPacing(it, now) }
}

/**
 * The host a request went to, which is what the cooldown is kept against.
 *
 * A URL that cannot be parsed falls back to itself: two different unparseable URLs then keep separate
 * records, which is the safe direction.
 */
internal fun pacingHostOf(url: String): String =
  runCatching { java.net.URI(url).host }.getOrNull()?.lowercase() ?: url
