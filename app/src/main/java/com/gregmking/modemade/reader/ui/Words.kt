package com.gregmking.modemade.reader.ui

import android.content.Context
import android.text.format.DateUtils
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.data.db.Article
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** The part of a list an article stands in. */
internal enum class Day(val title: Int) { Today(R.string.today), Yesterday(R.string.yesterday), Earlier(R.string.earlier) }

private fun Long.date(zone: ZoneId): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

internal fun dayOf(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Day {
    val today = now.date(zone)
    return when {
        !at.date(zone).isBefore(today) -> Day.Today
        at.date(zone) == today.minusDays(1) -> Day.Yesterday
        else -> Day.Earlier
    }
}

/** "2 hr. ago", "Yesterday", "Wednesday", "December 12", in the phone's language. */
internal fun timeWords(context: Context, at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val date = at.date(zone)
    return when {
        now - at < DateUtils.MINUTE_IN_MILLIS -> context.getString(R.string.just_now)
        dayOf(at, now, zone) == Day.Today -> DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
        dayOf(at, now, zone) == Day.Yesterday -> context.getString(R.string.yesterday)
        date.isAfter(now.date(zone).minusDays(7)) -> DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_WEEKDAY)
        else -> DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE)
    }
}

/** The address of a site as people say it. */
internal fun plainAddress(url: String): String = url.substringAfter("://").removePrefix("www.").trimEnd('/')

/** Started, and not read to the end. */
internal val Article.isBegun: Boolean get() = progress > 0f && progress < Article.READ

/** How long it takes to read, or null while that isn't known. */
internal val Article.minutes: Int? get() = words?.takeIf { it > 0 && !isPartial }?.let { ((it + WORDS_A_MINUTE / 2) / WORDS_A_MINUTE).coerceAtLeast(1) }

/** What is left of one that was begun. */
internal val Article.minutesLeft: Int? get() = words?.takeIf { isBegun && it > 0 }?.let { (it * (1 - progress) / WORDS_A_MINUTE).roundToInt().coerceAtLeast(1) }

private const val WORDS_A_MINUTE = 230
