package com.gregmking.modemade.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppStyledText
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.ButtonKind
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.reader.PlatformWelcomeArt
import com.gregmking.modemade.reader.PlatformWelcomeGround
import com.gregmking.modemade.reader.PlatformWelcomeIsCentered
import com.gregmking.modemade.reader.R

/** The first thing a new install shows, until someone adds a site, brings a list or skips it. */
@Composable
internal fun WelcomePage(add: () -> Unit, import: () -> Unit, skip: () -> Unit) = Box(Modifier.fillMaxSize().background(Modemade.tokens.colors.page)) {
    PlatformWelcomeGround()
    // As high as the screen where it fits, so that the buttons are at its end. It scrolls where it doesn't.
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), Alignment.TopCenter) {
        val screen = maxHeight
        val align = if (PlatformWelcomeIsCentered) TextAlign.Center else TextAlign.Start
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = screen).padding(horizontal = 24.dp, vertical = 20.dp)) {
            // On a phone on its side there is no room for it.
            if (screen >= 560.dp) Box(Modifier.fillMaxWidth().weight(1f).heightIn(min = 180.dp), Alignment.Center) { PlatformWelcomeArt() } else Spacer(Modifier.height(8.dp))
            AppStyledText(stringResource(R.string.launcher_name), Modemade.tokens.typography.hero, Modifier.fillMaxWidth().semantics { heading() }, align = align)
            AppStyledText(stringResource(R.string.welcome_detail), Modemade.tokens.typography.body, Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 36.dp), Modemade.tokens.colors.secondaryText, align = align)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(stringResource(R.string.welcome_add), add, Modifier.fillMaxWidth(), icon = { AppSymbol(UiSymbol.Add) })
                AppButton(stringResource(R.string.welcome_import), import, Modifier.fillMaxWidth(), ButtonKind.Secondary)
                AppButton(stringResource(R.string.skip), skip, Modifier.align(Alignment.CenterHorizontally), ButtonKind.Text)
            }
        }
    }
}
