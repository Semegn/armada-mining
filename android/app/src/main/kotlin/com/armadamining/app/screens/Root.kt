package com.armadamining.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.armadamining.app.AppState
import com.armadamining.app.Screen
import com.armadamining.app.ui.ButtonLook
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Caps
import com.armadamining.app.ui.DialogHost
import com.armadamining.app.ui.LocalWide
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.VSpace
import com.armadamining.app.ui.Wide
import kotlinx.coroutines.launch

private val scheme = lightColorScheme(
    primary = C.amber700, onPrimary = Color.White, secondary = C.amber700, surface = Color.White, onSurface = C.stone900,
    background = C.paper, onBackground = C.stone900, error = C.red700, surfaceTint = Color.Transparent,
)

@Composable
fun ArmadaApp(app: AppState) = MaterialTheme(scheme) {
    CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(C.amber700, C.amber200)) {
        val edges = WindowInsets.safeDrawing
        BoxWithConstraints(Modifier.fillMaxSize().background(C.paper).windowInsetsPadding(edges.only(WindowInsetsSides.Horizontal))) {
            CompositionLocalProvider(LocalWide provides Wide(sm = maxWidth >= 640.dp, lg = maxWidth >= 1024.dp)) {
                Column {
                    // Behind the clock and battery: the website's dark theme colour.
                    Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(edges).background(C.stone900))
                    Box(Modifier.weight(1f).consumeWindowInsets(edges.only(WindowInsetsSides.Top))) { key(app.generation) { Screens(app) } }
                }
                DialogHost(app.dialogs)
            }
        }
    }
}

@Composable
private fun Screens(app: AppState) {
    val screen = app.screen
    // These three stand outside the part of the website that knows the chosen language, so it starts in English again.
    if (screen == Screen.Loading || screen == Screen.StartupError || screen == Screen.LoadingProfile) LaunchedEffect(Unit) { app.chooseLanguage("en") }
    when (screen) {
        Screen.Loading -> Waiting("Loading…")
        Screen.LoadingProfile -> Waiting("Loading profile…")
        Screen.StartupError -> StartupError(app)
        else -> if (app.languageLoading) Waiting("Loading language…") else when (screen) {
            Screen.Login -> Login(app)
            Screen.SitePicker -> SitePicker(app)
            else -> Shell(app)
        }
    }
}

@Composable
private fun Waiting(text: String) = Box(Modifier.fillMaxSize().background(C.stone50), Alignment.Center) { Txt(text, color = C.stone500) }

@Composable
private fun StartupError(app: AppState) = Centred(448) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Caps("Startup Error", size = 12, color = C.red700)
        VSpace(8)
        Txt(app.startupError, Modifier.background(C.red50).border(1.dp, C.red200).padding(17.dp, 13.dp), color = C.stone700, align = TextAlign.Center)
        VSpace(16)
        PushButton("Sign out", ButtonLook(Color.Transparent, C.stone600, null, 0, 0)) { app.scope.launch { app.signOut() } }
    }
}

/** A page in the middle of the screen that scrolls when it is taller than the space above the keyboard. */
@Composable
fun Centred(maxWidth: Int, vertical: Int = 16, content: @Composable ColumnScope.() -> Unit) =
    BoxWithConstraints(Modifier.fillMaxSize().background(C.stone50).imePadding()) {
        val height = this.maxHeight
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().heightIn(min = height).navigationBarsPadding().padding(16.dp, vertical.dp), Alignment.Center) {
                Column(Modifier.widthIn(max = maxWidth.dp).fillMaxWidth(), content = content)
            }
        }
    }

/** A tab with a fixed set of things on it, such as the Inputs. */
@Composable
fun ScrollPage(content: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
    val side = maxOf(16.dp, (maxWidth - 1152.dp) / 2 + 16.dp)
    val bottom = WindowInsets.navigationBars.exclude(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(side, 24.dp, side, 24.dp + bottom), content = content)
}

/** A tab's content: a scrolling list as wide as the website's (at most 1152), above the keyboard. */
@Composable
fun Page(state: LazyListState = rememberLazyListState(), content: LazyListScope.(width: Dp) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val side = maxOf(16.dp, (maxWidth - 1152.dp) / 2 + 16.dp)
    val width = maxWidth - side * 2
    val bottom = WindowInsets.navigationBars.exclude(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
    LazyColumn(Modifier.fillMaxSize().imePadding(), state, PaddingValues(side, 24.dp, side, 24.dp + bottom)) { content(width) }
}
