package com.armadamining.app.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.armadamining.app.AppState
import com.armadamining.app.ui.ButtonLook
import com.armadamining.app.ui.ButtonRow
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Caps
import com.armadamining.app.ui.Labelled
import com.armadamining.app.ui.PageTitleRow
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.Select
import com.armadamining.app.ui.TableRow
import com.armadamining.app.ui.TextInput
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.VSpace
import com.armadamining.app.ui.frame
import com.armadamining.app.ui.topLine
import com.armadamining.core.EN_STRINGS
import com.armadamining.core.SUPPORTED_LOCALES
import com.armadamining.core.id
import com.armadamining.core.rowOf
import com.armadamining.core.text
import kotlinx.coroutines.launch
import java.time.Instant
import kotlin.math.roundToInt

private val translate = ButtonLook(C.stone900, Color.White, null, 16, 8, disabledBg = C.stone400)
private val save = ButtonLook(C.amber700, Color.White, null, 16, 8, disabledBg = C.stone400)

/** The super admin's Language tab: every text of the app, with its translation beside it. */
@Composable
fun TranslationsAdmin(app: AppState) {
    val t = app::t
    var language by remember { mutableStateOf(SUPPORTED_LOCALES[1].code) }
    var edits by remember { mutableStateOf(emptyMap<String, String>()) }
    var stored by remember { mutableStateOf(emptyMap<String, String>()) }
    var loading by remember { mutableStateOf(true) }
    var translating by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var savedAt by remember { mutableStateOf<Instant?>(null) }
    val here = rememberCoroutineScope()

    LaunchedEffect(language) {
        loading = true
        edits = emptyMap()
        stored = emptyMap()
        stored = app.db.select("translations", "locale" to language, columns = "key,value").rows.associate { (it.text("key") ?: "") to (it.text("value") ?: "") }
        edits = stored
        loading = false
    }

    fun autoTranslate() = here.launch {
        translating = true
        progress = 0
        val code = language
        val done = LinkedHashMap<String, String>()
        EN_STRINGS.entries.forEachIndexed { i, (key, english) ->
            done[key] = app.translator.translate(english, code)
            progress = ((i + 1) * 100.0 / EN_STRINGS.size).roundToInt()
        }
        edits = done
        translating = false
    }

    fun saveAll() = app.scope.launch {
        saving = true
        val code = language
        app.db.upsert("translations", edits.filterValues { it.isNotBlank() }.map { (key, value) ->
            rowOf("locale" to code, "key" to key, "value" to value, "updated_by" to app.profile?.id)
        }, "locale,key")
        saving = false
        savedAt = Instant.now()
        app.reloadLanguage(code)
    }

    val texts = remember { EN_STRINGS.entries.toList() }
    val sideways = rememberScrollState()
    Page { width ->
        item {
            PageTitleRow(t("lang.title"), t("lang.subtitle")) { SavedAt(app, savedAt) }
            VSpace(16)
            Column(Modifier.fillMaxWidth().background(Color.White).frame(C.stone200, top = true).padding(17.dp)) {
                ButtonRow(align = Alignment.Bottom) {
                    Labelled(t("lang.editLang")) {
                        Select(language, SUPPORTED_LOCALES.filter { it.code != "en" }.map { it.code to "${it.name} (${it.code})" }, { language = it }, t("lang.editLang"), Modifier.width(200.dp))
                    }
                    PushButton(if (translating) "${t("lang.translating")}… $progress%" else t("lang.autoTranslate"), translate, enabled = !translating) { autoTranslate() }
                    PushButton(if (saving) t("lang.saving") else t("lang.save"), save, enabled = !saving && edits.isNotEmpty()) { saveAll() }
                }
                if (loading) Txt(t("lang.loading"), Modifier.padding(vertical = 16.dp), 12, C.stone500)
            }
        }
        if (!loading) {
            // On a phone the last column stays wide enough to type in; the table scrolls sideways.
            val last = maxOf(200.dp, width - 36.dp - 186.dp - 256.dp)
            item {
                InCard {
                    Line(sideways, Modifier.background(C.stone100).frame(C.stone200, top = true)) {
                        listOf(t("lang.key") to 186.dp, t("lang.english") to 256.dp, (SUPPORTED_LOCALES.find { it.code == language }?.name ?: language) to last)
                            .forEach { (title, w) -> Caps(title, Modifier.width(w).padding(12.dp, 8.dp)) }
                    }
                }
            }
            items(texts.size) { i ->
                val (key, english) = texts[i]
                InCard(last = i == texts.lastIndex) {
                    Line(sideways, Modifier.topLine(C.stone100).frame(C.stone200, bottom = i == texts.lastIndex)) {
                        Txt(key, Modifier.width(186.dp).padding(12.dp, 8.dp), 10, C.stone400, softWrap = false)
                        Txt(english, Modifier.width(256.dp).padding(12.dp, 8.dp), 12, C.stone500)
                        Box(Modifier.width(last).padding(12.dp, 8.dp)) {
                            val value = edits[key] ?: ""
                            val changed = value.isNotEmpty() && value != stored[key]
                            TextInput(value, { edits = edits + (key to it) }, key, placeholder = english,
                                underlined = if (changed) C.amber400 else C.stone200, textColor = if (changed) C.stone900 else C.stone700)
                        }
                    }
                }
            }
        }
        if (loading) item { Box(Modifier.fillMaxWidth().background(C.stone200).padding(top = 1.dp)) }
    }
}

/** One piece of the white card around the table. */
@Composable
private fun InCard(last: Boolean = false, content: @Composable () -> Unit) = Box(
    Modifier.fillMaxWidth().background(Color.White).frame(C.stone200, bottom = last).padding(start = 17.dp, end = 17.dp, bottom = if (last) 17.dp else 0.dp),
) { content() }

@Composable
private fun Line(scroll: ScrollState, modifier: Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) = TableRow(scroll, modifier, content)
