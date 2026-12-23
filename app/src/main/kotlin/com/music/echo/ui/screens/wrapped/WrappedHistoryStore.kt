package com.music.echo.ui.screens.wrapped

import android.content.Context
import androidx.core.content.edit
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONObject

data class SavedWrappedSnapshot(
  val year: Int,
  val listeningAge: Int,
  val totalMinutes: Long,
  val topArtistName: String?,
  val topSongTitle: String?,
  val soundStatusName: String?,
  val savedAtMillis: Long,
)

/**
 * Lightweight persistence for prior Wrapped sessions so returning users can guess how their
 * Listening Age evolved compared to an earlier Wrapped run or year.
 */
object WrappedHistoryStore {
  private const val PREFS_NAME = "echo_wrapped_history"
  private const val KEY_PREFIX = "year_"
  private val clearEpoch = AtomicLong(0L)

  fun currentClearEpoch(): Long = clearEpoch.get()

  fun clearAll(context: Context) {
    synchronized(this) {
      clearEpoch.incrementAndGet()
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      prefs.edit(commit = true) { clear() }
    }
  }

  fun saveSnapshot(
    context: Context,
    year: Int,
    snapshot: SavedWrappedSnapshot,
    expectedClearEpoch: Long? = null,
  ) {
    if (year <= 1970) return
    synchronized(this) {
      if (expectedClearEpoch != null && expectedClearEpoch != clearEpoch.get()) return
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val payload =
        JSONObject()
          .put("year", snapshot.year)
          .put("listeningAge", snapshot.listeningAge)
          .put("totalMinutes", snapshot.totalMinutes)
          .putOpt("topArtistName", snapshot.topArtistName)
          .putOpt("topSongTitle", snapshot.topSongTitle)
          .putOpt("soundStatusName", snapshot.soundStatusName)
          .put("savedAtMillis", snapshot.savedAtMillis)
          .toString()
      prefs.edit(commit = true) { putString("$KEY_PREFIX$year", payload) }
    }
  }

  fun findPreviousSnapshot(context: Context, currentYear: Int): SavedWrappedSnapshot? {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.all.entries
      .asSequence()
      .filter { it.key.startsWith(KEY_PREFIX) }
      .mapNotNull { (_, raw) -> (raw as? String)?.let(::parseSnapshot) }
      .filter { it.year < currentYear }
      .maxByOrNull { it.year }
  }

  fun parseSnapshot(raw: String): SavedWrappedSnapshot? = runCatching {
    val obj = JSONObject(raw)
    val year = obj.optInt("year", 0)
    val age = obj.optInt("listeningAge", 0)
    if (year <= 1970 || age <= 0) return null
    SavedWrappedSnapshot(
      year = year,
      listeningAge = age,
      totalMinutes = obj.optLong("totalMinutes", 0L),
      topArtistName = obj.optString("topArtistName").takeIf { it.isNotBlank() },
      topSongTitle = obj.optString("topSongTitle").takeIf { it.isNotBlank() },
      soundStatusName = obj.optString("soundStatusName").takeIf { it.isNotBlank() },
      savedAtMillis = obj.optLong("savedAtMillis", 0L),
    )
  }
    .getOrNull()
}
