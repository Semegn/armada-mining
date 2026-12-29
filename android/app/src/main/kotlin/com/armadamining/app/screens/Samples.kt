package com.armadamining.app.screens

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Scale
import com.armadamining.app.AppState
import com.armadamining.app.ChosenPhoto
import com.armadamining.app.UnreadablePhoto
import com.armadamining.app.choosePhotosIntent
import com.armadamining.app.chosenPhotos
import com.armadamining.app.forgetPhotos
import com.armadamining.app.newCameraPhoto
import com.armadamining.app.shrinkPhoto
import com.armadamining.app.ui.ButtonLook
import com.armadamining.app.ui.ButtonRow
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Caps
import com.armadamining.app.ui.CheckRow
import com.armadamining.app.ui.DateField
import com.armadamining.app.ui.ErrorBox
import com.armadamining.app.ui.Gap
import com.armadamining.app.ui.Grid
import com.armadamining.app.ui.Look
import com.armadamining.app.ui.Note
import com.armadamining.app.ui.NotesField
import com.armadamining.app.ui.NumberField
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.SelectField
import com.armadamining.app.ui.Tag
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.VSpace
import com.armadamining.app.ui.card
import com.armadamining.app.ui.topLine
import com.armadamining.core.Clock
import com.armadamining.core.Js
import com.armadamining.core.byNewest
import com.armadamining.core.canAddPrimary
import com.armadamining.core.canEditPrimary
import com.armadamining.core.date
import com.armadamining.core.fmtNum
import com.armadamining.core.id
import com.armadamining.core.isNullish
import com.armadamining.core.plus
import com.armadamining.core.rowOf
import com.armadamining.core.shown
import com.armadamining.core.text
import com.armadamining.core.thumbPath
import com.armadamining.core.todayISO
import com.armadamining.core.truthy
import com.armadamining.core.withThumbs
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import com.armadamining.core.Row as Record

data class SampleForm(val date: String = todayISO(), val depth: String = "", val type: String = "quartz", val gold: Boolean = false, val description: String = "")

/** The samples part of one pit's card. It is kept by the page, because cards scrolled out of sight are taken down. */
class SamplesState {
    val form = FormState { SampleForm() }
    var photos by mutableStateOf(emptyList<ChosenPhoto>())
}

private fun Record.photoPaths(): List<String> = (this["photo_paths"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }

@Composable
fun SamplesPanel(app: AppState, shaft: Record, samples: SamplesState) {
    val t = app::t
    val context = LocalContext.current.applicationContext
    val profile = app.profile ?: return
    val state = samples.form
    val own = remember(app.data, shaft.id) { app.data.samples.filter { it.text("shaft_id") == shaft.id }.sortedWith(byNewest) }

    fun reset() {
        forgetPhotos(context, samples.photos)
        samples.photos = emptyList()
        state.close()
    }

    fun startEdit(s: Record) {
        forgetPhotos(context, samples.photos)
        samples.photos = emptyList()
        state.edit(s, SampleForm(s.date ?: "", s.shown("depth_m"), s.text("sample_type") ?: "", s.truthy("visible_gold"), s.text("description") ?: ""))
    }

    /** Sends the photos and gives what went wrong, or null. `uploaded` gets the photos that are stored. */
    suspend fun send(folder: String, uploaded: MutableList<String>): String? {
        for (chosen in samples.photos) {
            val small = try { shrinkPhoto(context, chosen.uri) } catch (e: UnreadablePhoto) { return e.message }
            val path = "$folder/${Clock.now()}-${uploaded.size}.jpg"
            app.supabase.uploadPhoto(path, small.photo)?.let { return it.message }
            uploaded += path
            app.supabase.uploadPhoto(thumbPath(path), small.preview)?.let { return it.message }
        }
        return null
    }

    fun save() = app.scope.launch {
        val form = state.form
        val editing = state.editing
        state.error = when {
            form.description.isBlank() -> t("samples.needDescription")
            form.depth.isNotEmpty() && !(Js.number(form.depth) >= 0) -> t("samples.badDepth")
            else -> ""
        }
        if (state.error.isNotEmpty()) return@launch
        // Photos go up first; the sample is only saved once they are stored.
        state.saving = true
        val uploaded = mutableListOf<String>()
        val problem = send("${app.site?.id}/${shaft.id}", uploaded)
        if (problem != null) {
            if (uploaded.isNotEmpty()) app.supabase.removePhotos(withThumbs(uploaded))
            state.saving = false
            state.error = "${t("samples.photoFailed")} $problem"
            return@launch
        }
        val fields = rowOf(
            "date" to form.date, "depth_m" to if (form.depth.isEmpty()) null else Js.number(form.depth), "sample_type" to form.type,
            "visible_gold" to form.gold, "description" to form.description.trim(), "photo_paths" to editing?.photoPaths().orEmpty() + uploaded,
        )
        val done = if (editing != null) state.change(app, "shaft_samples", editing, fields)
        else state.add { app.db.insert("shaft_samples", fields + rowOf("site_id" to app.site?.id, "shaft_id" to shaft.id, "logged_by" to profile.id)) }
        if (!done) {
            if (uploaded.isNotEmpty()) app.supabase.removePhotos(withThumbs(uploaded))
            return@launch
        }
        reset()
        app.refresh()
    }

    fun delete() = app.scope.launch {
        val e = state.editing ?: return@launch
        if (!state.delete(app, "shaft_samples", "${t("samples.confirmDelete")}\n${e.date} · ${shaft.text("name")}")) return@launch
        if (!app.demo && e.photoPaths().isNotEmpty()) app.supabase.removePhotos(withThumbs(e.photoPaths()))
        reset()
        app.refresh()
    }

    VSpace(12)
    Column(Modifier.fillMaxWidth().topLine(C.stone100).padding(top = 13.dp)) {
        Caps("${t("samples.title")} (${own.size})")
        VSpace(4)
        if (canAddPrimary(profile) || state.editing != null) {
            Column(Modifier.fillMaxWidth().background(C.stone50).border(1.dp, C.stone200).padding(13.dp)) {
                val form = state.form
                state.editing?.let {
                    Caps("${t("samples.editing")} ${it.date}", color = C.amber800)
                    VSpace(8)
                }
                Grid(2, 8, listOf(
                    { DateField(t("samples.date"), form.date) { state.form = form.copy(date = it) } },
                    { NumberField(t("samples.depth"), form.depth) { state.form = form.copy(depth = it) } },
                    { SelectField(t("samples.type"), form.type, listOf("quartz", "stone", "other").map { it to t("samples.$it") }) { state.form = form.copy(type = it) } },
                    {
                        CheckRow(form.gold, { state.form = form.copy(gold = it) }, Modifier.fillMaxWidth().padding(top = 20.dp).padding(vertical = 8.dp)) {
                            Txt(t("samples.visibleGold"), size = 12, color = C.stone700)
                        }
                    },
                ))
                VSpace(8)
                NotesField(t("samples.description"), form.description, t("samples.descriptionHint"), 3) { state.form = form.copy(description = it) }
                VSpace(8)
                Caps(t("samples.photos"))
                VSpace(4)
                if (app.demo) Note(t("samples.demoNoPhotos"), h = 8, v = 4) else PhotoChooser(t("samples.photos"), samples)
                ErrorBox(state.error)
                VSpace(8)
                FormButtons(app, state, t("samples.saving"), t("samples.save"), ::save, ::delete, onCancel = if (state.editing != null) ::reset else null)
            }
            VSpace(12)
        }
        if (own.isEmpty()) Txt(t("samples.none"), size = 12, color = C.stone400)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            own.forEach { s ->
                Column(Modifier.fillMaxWidth().card().padding(13.dp, 9.dp)) {
                    ButtonRow(gap = 8) {
                        Txt(s.date ?: "", size = 12, weight = FontWeight.SemiBold)
                        if (!s.isNullish("depth_m")) Txt("${fmtNum(s["depth_m"], 1)} m", size = 12, color = C.stone600)
                        Tag(t("samples.${s.text("sample_type")}"), C.stone100, C.stone600)
                        if (s.truthy("visible_gold")) Tag(t("samples.visibleGold"), C.amber100, C.amber900)
                        if (canEditPrimary(profile, s)) PushButton(t("edit.edit"), Look.edit) { startEdit(s) }
                    }
                    Gap(4)
                    Txt(s.text("description") ?: "", size = 12, color = C.stone700)
                    if (!app.demo) SamplePhotos(app, s.photoPaths())
                }
            }
        }
    }
}

private val chooseFiles = ButtonLook(C.stone100, C.stone900, C.stone500, 8, 3)

/** Looks and works like a browser's photo field: a button, and beside it what is chosen. */
@Composable
private fun PhotoChooser(title: String, samples: SamplesState) {
    val context = LocalContext.current
    var camera by rememberSaveable { mutableStateOf<Uri?>(null) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val chosen = if (result.resultCode == Activity.RESULT_OK) chosenPhotos(context, result.data, camera) else emptyList()
        if (chosen.isNotEmpty()) {
            forgetPhotos(context, samples.photos)
            samples.photos = chosen
        }
    }
    val photos = samples.photos
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) {
            val place = newCameraPhoto(context)
            camera = place
            chooser.launch(choosePhotosIntent(title, place))
        }.semantics(mergeDescendants = true) { contentDescription = title },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt("Choose Files", Modifier.background(chooseFiles.bg).border(1.dp, C.stone400).padding(9.dp, 5.dp), 12)
        Gap(6)
        Txt(when (photos.size) { 0 -> "No file chosen"; 1 -> photos[0].name; else -> "${photos.size} files" }, Modifier.weight(1f), 12)
    }
}

/** The previews of a sample's photos. The full photo is only downloaded when one is tapped. */
@Composable
private fun SamplePhotos(app: AppState, paths: List<String>) {
    if (paths.isEmpty()) return
    var previews by remember(paths) { mutableStateOf<Map<String, String?>?>(null) }
    var open by remember(paths) { mutableStateOf<String?>(null) }
    LaunchedEffect(paths) { previews = app.photos.previews(paths) }
    val links = previews ?: return
    Gap(8)
    ButtonRow(gap = 8) {
        paths.forEach { path ->
            // Photos saved before previews existed show the full photo instead.
            var link by remember(path, links[path]) { mutableStateOf(links[path]) }
            LaunchedEffect(path, links[path]) { if (link == null) link = app.photos.full(path) }
            Box(Modifier.size(80.dp).background(C.stone100).border(1.dp, C.stone200).clickable(role = Role.Button) { open = path }.semantics { contentDescription = "Photo" }) {
                if (link != null) AsyncImage(link, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
    }
    open?.let { path -> OpenPhoto(app, path, links[path]) { open = null } }
}

/** One photo on the whole screen: its preview, dimmed, until the full photo has arrived. A tap or Back closes it. */
@Composable
private fun OpenPhoto(app: AppState, path: String, preview: String?, onClose: () -> Unit) =
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var full by remember { mutableStateOf<String?>(null) }
        var shown by remember { mutableStateOf(false) }
        val density = LocalDensity.current.density
        val scale = remember(density) { NotEnlarged(density) }
        val context = LocalContext.current
        fun photo(link: String) = ImageRequest.Builder(context).data(link).scale(Scale.FIT).build()
        LaunchedEffect(path) { full = app.photos.full(path) }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.9f)).clickable(onClick = onClose).safeDrawingPadding(), Alignment.Center) {
            if (!shown && preview != null) AsyncImage(remember { photo(preview) }, null, Modifier.fillMaxSize().padding(16.dp).alpha(0.6f), contentScale = scale)
            full?.let { link -> AsyncImage(remember(link) { photo(link) }, "Photo", Modifier.fillMaxSize().padding(16.dp), contentScale = scale, onSuccess = { shown = true }) }
            Box(Modifier.align(Alignment.TopEnd).clickable(role = Role.Button, onClick = onClose).padding(16.dp, 12.dp)) { Txt("✕", size = 30, color = Color.White) }
        }
    }

/** As large as fits, but at most one dp for each pixel of the photo, as on the website. */
private class NotEnlarged(private val density: Float) : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor {
        val factor = minOf(dstSize.width / srcSize.width, dstSize.height / srcSize.height, density)
        return ScaleFactor(factor, factor)
    }
}
