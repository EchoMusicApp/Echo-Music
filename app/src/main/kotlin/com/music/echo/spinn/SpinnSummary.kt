package echo.music.iad1tya.spinn

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import echo.music.iad1tya.constants.SummaryLastMonthlyKey
import echo.music.iad1tya.constants.SummaryLastWeeklyKey
import echo.music.iad1tya.constants.SummaryLastYearlyKey
import echo.music.iad1tya.constants.SummaryMonthlyDayKey
import echo.music.iad1tya.constants.SummaryMonthlyOnKey
import echo.music.iad1tya.constants.SummaryWeeklyDayKey
import echo.music.iad1tya.constants.SummaryWeeklyOnKey
import echo.music.iad1tya.constants.SummaryYearlyOnKey
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.entities.SongWithStats
import echo.music.iad1tya.utils.dataStore
import echo.music.iad1tya.utils.get
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

enum class SummaryPeriod(val label: String) {
  WEEKLY("Weekly"),
  MONTHLY("Monthly"),
  YEARLY("Yearly"),
}

/** A recap that is ready to show: which period, which days it covers and what marks it as shown. */
data class SummaryDue(
  val period: SummaryPeriod,
  val from: LocalDate,
  val to: LocalDate,
  val key: String,
)

data class SummaryData(
  val period: SummaryPeriod,
  val rangeText: String,
  val totalMs: Long,
  val songCount: Int,
  val artistCount: Int,
  val topSongs: List<SongWithStats>,
  val topArtists: List<String>,
)

/** Listening times are stored as local date and time read as UTC, so days are converted the same way. */
private fun LocalDate.startMs(): Long = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()

fun formatListeningTime(ms: Long): String {
  val minutes = ms / 60_000L
  return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
}

private fun rangeText(period: SummaryPeriod, from: LocalDate, to: LocalDate): String =
  when (period) {
    SummaryPeriod.YEARLY -> "Year ${from.year}"
    SummaryPeriod.MONTHLY ->
      if (from.dayOfMonth == 1 && from.plusMonths(1).minusDays(1) == to) {
        from.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
      } else {
        "${from.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))} - " +
          to.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
      }
    SummaryPeriod.WEEKLY ->
      "${from.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))} - " +
        to.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
  }

suspend fun loadSummary(
  database: MusicDatabase,
  period: SummaryPeriod,
  from: LocalDate,
  to: LocalDate,
): SummaryData =
  withContext(Dispatchers.IO) {
    val fromMs = from.startMs() - 1
    val toMs = to.plusDays(1).startMs()
    SummaryData(
      period = period,
      rangeText = rangeText(period, from, to),
      totalMs = database.getTotalPlayTimeInRange(fromMs, toMs).first() ?: 0L,
      songCount = database.getUniqueSongCountInRange(fromMs, toMs).first(),
      artistCount = database.getUniqueArtistCountInRange(fromMs, toMs).first(),
      topSongs =
        database.mostPlayedSongsStats(fromTimeStamp = fromMs, toTimeStamp = toMs, limit = 5).first(),
      topArtists =
        database
          .mostPlayedArtists(fromTimeStamp = fromMs, toTimeStamp = toMs, limit = 3)
          .first()
          .map { it.title },
    )
  }

/** A recap of "now", used by the Preview buttons in settings. */
fun previewRange(period: SummaryPeriod, today: LocalDate = LocalDate.now()): Pair<LocalDate, LocalDate> =
  when (period) {
    SummaryPeriod.WEEKLY -> today.minusDays(6) to today
    SummaryPeriod.MONTHLY -> today.withDayOfMonth(1) to today
    SummaryPeriod.YEARLY -> LocalDate.of(today.year, 1, 1) to today
  }

private suspend fun Context.remember(key: Preferences.Key<String>, value: String) {
  dataStore.edit { it[key] = value }
}

/**
 * The next recap that is due today, or null. The first time this runs it only notes the current
 * period, so a new install does not show a recap straight away.
 */
suspend fun findDueSummary(context: Context, today: LocalDate = LocalDate.now()): SummaryDue? {
  val ds = context.dataStore

  if (ds.get(SummaryYearlyOnKey, true)) {
    val target = today.year - 1
    val done = ds.get(SummaryLastYearlyKey, "").toIntOrNull()
    if (done == null) context.remember(SummaryLastYearlyKey, target.toString())
    else if (done < target) {
      return SummaryDue(
        SummaryPeriod.YEARLY,
        LocalDate.of(target, 1, 1),
        LocalDate.of(target, 12, 31),
        target.toString(),
      )
    }
  }

  if (ds.get(SummaryMonthlyOnKey, true)) {
    val day = ds.get(SummaryMonthlyDayKey, 1).coerceIn(1, 28)
    val occurrence =
      if (today.dayOfMonth >= day) today.withDayOfMonth(day)
      else today.minusMonths(1).withDayOfMonth(day)
    val last = ds.get(SummaryLastMonthlyKey, "")
    if (last.isEmpty()) context.remember(SummaryLastMonthlyKey, occurrence.toString())
    else if (last != occurrence.toString()) {
      return SummaryDue(
        SummaryPeriod.MONTHLY,
        occurrence.minusMonths(1),
        occurrence.minusDays(1),
        occurrence.toString(),
      )
    }
  }

  if (ds.get(SummaryWeeklyOnKey, true)) {
    val day = DayOfWeek.of(ds.get(SummaryWeeklyDayKey, 7).coerceIn(1, 7))
    val occurrence = today.with(TemporalAdjusters.previousOrSame(day))
    val last = ds.get(SummaryLastWeeklyKey, "")
    if (last.isEmpty()) context.remember(SummaryLastWeeklyKey, occurrence.toString())
    else if (last != occurrence.toString()) {
      return SummaryDue(
        SummaryPeriod.WEEKLY,
        occurrence.minusDays(7),
        occurrence.minusDays(1),
        occurrence.toString(),
      )
    }
  }
  return null
}

suspend fun markSummaryShown(context: Context, due: SummaryDue) {
  context.remember(
    when (due.period) {
      SummaryPeriod.WEEKLY -> SummaryLastWeeklyKey
      SummaryPeriod.MONTHLY -> SummaryLastMonthlyKey
      SummaryPeriod.YEARLY -> SummaryLastYearlyKey
    },
    due.key,
  )
}

/** The next due recap with something to show. Recaps of silent periods are skipped. */
suspend fun nextSummaryToShow(context: Context, database: MusicDatabase): Pair<SummaryDue, SummaryData>? {
  repeat(4) {
    val due = findDueSummary(context) ?: return null
    val data = loadSummary(database, due.period, due.from, due.to)
    if (data.totalMs > 0L) return due to data
    markSummaryShown(context, due)
  }
  return null
}
