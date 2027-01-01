package com.gregmking.modemade.reader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppActionPair
import com.gregmking.modemade.design.api.AppPanel
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.decisions
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.data.db.ListedArticle

/** What was just saved from another app. [saved] is null if there was no link in what it shared. */
@Composable
internal fun SaveSheet(saved: ListedArticle?, undo: () -> Unit, open: () -> Unit, close: () -> Unit) = AppPanel(close, stringResource(R.string.close)) {
    val side = Modemade.tokens.spacing.page + Modemade.tokens.spacing.textInset
    if (saved == null) return@AppPanel PanelTitle(stringResource(R.string.save_no_link))
    Column(Modifier.fillMaxWidth().padding(horizontal = side).padding(bottom = 16.dp), Arrangement.spacedBy(18.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            saved.article.pictureUrl?.let { url ->
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(Modemade.decisions.articles.pictureCorner)).clearAndSetSemantics { }) { picture(url)?.invoke() }
            }
            Column(Modifier.weight(1f)) {
                AppText(stringResource(R.string.is_saved), Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, TextRole.Title)
                AppText(saved.article.title, role = TextRole.Supporting, tone = TextTone.Secondary, maxLines = 2)
            }
        }
        AppActionPair(LabeledAction(stringResource(R.string.open), open), LabeledAction(stringResource(R.string.undo), undo))
    }
}
