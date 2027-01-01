package com.gregmking.modemade.reader.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppMiniPlayer
import com.gregmking.modemade.design.api.AppPanel
import com.gregmking.modemade.design.api.AppReadingPlayer
import com.gregmking.modemade.design.api.AppSegmented
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.listening.Heard
import com.gregmking.modemade.reader.listening.Listening
import com.gregmking.modemade.reader.listening.Sentence
import java.text.DecimalFormat
import kotlin.math.abs
import kotlin.math.roundToInt

/** Which blocks of an article are on the screen. */
internal class ShownBlocks {
    var list: LazyListState? = null
    /** The first is the one that most of is there, and -1 is the title. */
    fun now(): IntRange {
        val layout = list?.layoutInfo ?: return Sentence.TITLE..Int.MAX_VALUE
        val seen = layout.visibleItemsInfo
        val top = layout.viewportStartOffset + layout.beforeContentPadding
        val first = seen.firstOrNull { it.offset + it.size / 2 >= top } ?: seen.lastOrNull() ?: return Sentence.TITLE..Int.MAX_VALUE
        return first.index - 1..maxOf(first.index, seen.last().index) - 1
    }
}

/** Keeps the sentence that is read in sight, until someone scrolls it away to look at something else. */
@Composable
internal fun FollowsTheVoice(heard: Heard, list: LazyListState) {
    val sentence = heard.sentence
    var before by remember { mutableStateOf<Sentence?>(null) }
    LaunchedEffect(sentence) {
        val last = before
        before = sentence
        if (list.isScrollInProgress) return@LaunchedEffect
        val layout = list.layoutInfo
        val top = layout.viewportStartOffset + layout.beforeContentPadding
        val bottom = layout.viewportEndOffset - layout.afterContentPadding
        // Roughly, since only the text itself knows its lines. A long paragraph is higher than the screen.
        fun placeOf(it: Sentence): Int? {
            val item = layout.visibleItemsInfo.firstOrNull { item -> item.index == it.block + 1 } ?: return null
            return item.offset + if (it.block == Sentence.TITLE) 0 else (item.size * it.from.toFloat() / heard.script.sentences.last { other -> other.block == it.block }.to).roundToInt()
        }
        if (last != null && placeOf(last)?.let { it > top - 200 && it < bottom } != true) return@LaunchedEffect
        val place = placeOf(sentence)
        if (place != null && place >= top && place < top + (bottom - top) * 0.6f) return@LaunchedEffect
        val inside = if (place == null) 0 else place - (layout.visibleItemsInfo.first { it.index == sentence.block + 1 }.offset)
        list.animateScrollToItem(sentence.block + 1, inside - (bottom - top) / 4)
    }
}

/** The controls while an article is read aloud, in place of its toolbar. */
@Composable
internal fun ListeningPlayer(heard: Heard, listening: Listening, chooseSpeed: () -> Unit) {
    val speed = speedWords(heard.speed)
    AppReadingPlayer(
        heard.isPlaying, stringResource(if (heard.isPlaying) R.string.pause else R.string.play), listening::toggle,
        { heard.progress }, stringResource(R.string.listening_progress), clock(heard.real(heard.sentence.startMs)), clock(heard.real(heard.script.totalMs)),
        LabeledAction(stringResource(R.string.previous_paragraph), listening::previous), LabeledAction(stringResource(R.string.next_paragraph), listening::next, heard.script.nextParagraph(heard.at) != null),
        LabeledAction(stringResource(R.string.speed), chooseSpeed), speed, LabeledAction(stringResource(R.string.stop_listening), listening::stop),
    )
}

/** The same on the tabs, small. */
@Composable
internal fun SmallPlayer(heard: Heard, listening: Listening, open: () -> Unit) {
    val left = ((heard.real(heard.script.totalMs - heard.sentence.startMs)) / 60_000f).roundToInt().coerceAtLeast(1)
    AppMiniPlayer(
        title = heard.article.title, subtitle = pluralStringResource(R.plurals.minutes_left, left, left),
        artwork = { picture(heard.article.pictureUrl)?.invoke() ?: AppSymbol(UiSymbol.Headphones) },
        playing = heard.isPlaying, toggleLabel = stringResource(if (heard.isPlaying) R.string.pause else R.string.play), openLabel = stringResource(R.string.open_article, heard.article.title),
        onToggle = listening::toggle, onOpen = open, progress = { heard.progress }, interactionKey = heard.article.id,
        extra = LabeledAction(stringResource(R.string.stop_listening), listening::stop, icon = { AppSymbol(UiSymbol.Close) }),
    )
}

@Composable
internal fun SpeedPanel(speed: Float, set: (Float) -> Unit, close: () -> Unit) = AppPanel(close, stringResource(R.string.close)) {
    PanelTitle(stringResource(R.string.speed))
    val nearest = Listening.SPEEDS.indices.minBy { abs(Listening.SPEEDS[it] - speed) }
    AppSegmented(Listening.SPEEDS.map { speedWords(it) }, nearest, { set(Listening.SPEEDS[it]) }, Modifier.fillMaxWidth().padding(horizontal = Modemade.tokens.spacing.page).padding(bottom = 24.dp))
}

/** "1.2×", with the decimal sign of the phone's language. */
internal fun speedWords(speed: Float): String = DecimalFormat("0.#").format(speed) + "×"

private fun clock(ms: Long): String = DateUtils.formatElapsedTime(ms / 1000).removePrefix("0")
