package com.armadamining.app.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.armadamining.app.AppState
import com.armadamining.app.ui.ButtonLook
import com.armadamining.app.ui.ButtonRow
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Caps
import com.armadamining.app.ui.ErrorBox
import com.armadamining.app.ui.Gap
import com.armadamining.app.ui.Logo
import com.armadamining.app.ui.Look
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.RadioRow
import com.armadamining.app.ui.Tag
import com.armadamining.app.ui.TextField
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.VSpace
import com.armadamining.app.ui.card
import com.armadamining.core.id
import com.armadamining.core.isPrimarySite
import com.armadamining.core.plus
import com.armadamining.core.rowOf
import com.armadamining.core.text
import com.armadamining.core.truthy
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import com.armadamining.core.Row as Record

private data class NewSite(val name: String = "", val location: String = "", val type: String = "alluvial")

private val clone = ButtonLook(Color.White, C.stone400, C.stone200, 8, 4, 10)
private val newSite = ButtonLook(Color.Transparent, C.stone500, null, 0, 12)

@Composable
fun SitePicker(app: AppState) {
    val t = app::t
    var showCreate by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf(NewSite()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    fun create() {
        error = ""
        saving = true
        app.scope.launch {
            // The site type is only sent for primary sites; new sites are alluvial by default.
            val primary = form.type == "primary"
            val added = app.db.insertAndReturn("sites", rowOf("name" to form.name.trim(), "location" to form.location.trim()) + (if (primary) rowOf("site_type" to "primary") else rowOf()))
            val site = added.row
            if (added.error != null || site == null) {
                error = added.error?.message ?: ""
                saving = false
                return@launch
            }
            app.db.insert("inputs", rowOf(
                "site_id" to site.id,
                "gold_price" to 0, "fuel_price" to 0, "rental_rate" to 0,
                "royalty_rate" to 0.07, "landowner_share" to 0.30,
                "target_cash_reserve" to 0, "efficiency_threshold" to 0,
                "opening_cash" to 0, "machine_hrs_opening" to 0,
                "fuel_barrels_opening" to 0, "fuel_per_barrel" to 200,
                "cleaning_fuel_rate" to 25, "prep_fuel_rate" to 20,
            ) + (if (primary) rowOf("sack_kg" to 25, "cutoff_g_per_sack" to 0.4, "excavator_on" to false) else rowOf()))
            saving = false
            showCreate = false
            form = NewSite()
            app.refreshSites()
            app.openSite(site)
        }
    }

    fun cloneSite(source: Record) {
        app.scope.launch {
            if (!app.dialogs.confirm("Clone \"${source.text("name")}\" as Demo Site?")) return@launch
            error = ""
            saving = true
            val added = app.db.insertAndReturn("sites", rowOf("name" to "${source.text("name")} (Demo)", "location" to source["location"]))
            val site = added.row
            if (added.error != null || site == null) {
                error = added.error?.message ?: ""
                saving = false
                return@launch
            }
            fun copyOf(row: Record) = JsonObject(row - "id" - "created_at") + rowOf("site_id" to site.id)
            app.db.selectOne("inputs", "site_id" to source.id).row?.let { app.db.insert("inputs", copyOf(it)) }
            for (table in listOf("daily_logs", "transactions")) {
                val rows = app.db.select(table, "site_id" to source.id).rows
                if (rows.isNotEmpty()) app.db.insert(table, rows.map(::copyOf))
            }
            saving = false
            app.refreshSites()
            app.dialogs.alert("Site cloned successfully! Please ensure your Supabase RLS policies allow the demo account to view this new site.")
        }
    }

    Centred(576, vertical = 48) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Logo(32)
            Gap(12)
            Column {
                Caps("Armada Mining", size = 14, color = C.stone900, weight = FontWeight.SemiBold)
                Caps(if (app.sites.isNotEmpty()) "Select a site to continue" else "No sites assigned yet")
            }
        }
        VSpace(32)

        app.sites.forEachIndexed { i, s ->
            if (i > 0) VSpace(12)
            Row(Modifier.fillMaxWidth().card().clickable { app.openSite(s) }.padding(21.dp, 17.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt(s.text("name") ?: "", Modifier.weight(1f, fill = false), weight = FontWeight.SemiBold)
                        if (isPrimarySite(s)) {
                            Gap(8)
                            Tag(t("site.primaryTag"), C.amber50, C.amber800)
                        }
                    }
                    if (s.truthy("location")) {
                        VSpace(2)
                        Caps(s.text("location") ?: "")
                    }
                }
                Gap(16)
                // Cloning copies daily logs and the statement only, so it is not offered for primary sites.
                if (app.isSuperAdmin && !isPrimarySite(s)) {
                    PushButton("Clone", clone) { cloneSite(s) }
                    Gap(16)
                }
                Caps("Enter →", size = 12, color = C.stone400)
            }
        }

        if (app.sites.isEmpty() && !app.isSuperAdmin) {
            Txt("Contact your admin to be assigned to a site.", Modifier.fillMaxWidth().padding(vertical = 32.dp), color = C.stone400, align = TextAlign.Center)
        }

        if (app.isSuperAdmin) {
            VSpace(24)
            if (!showCreate) {
                PushButton("+ New Site", newSite, Modifier.fillMaxWidth().dashedBorder(C.stone300)) { showCreate = true }
            } else {
                Column(Modifier.fillMaxWidth().card().padding(17.dp)) {
                    Caps("New Site", weight = FontWeight.SemiBold)
                    VSpace(12)
                    TextField("Site Name", form.name, "e.g. Armada North") { form = form.copy(name = it) }
                    VSpace(12)
                    TextField("Location", form.location, "e.g. Oromia Region") { form = form.copy(location = it) }
                    VSpace(12)
                    Caps(t("site.type"))
                    VSpace(4)
                    listOf("alluvial", "primary").forEach { type -> RadioRow(form.type == type, { form = form.copy(type = type) }, t("site.$type")) }
                    ErrorBox(error)
                    VSpace(12)
                    ButtonRow(gap = 8) {
                        PushButton(if (saving) "Creating…" else "Create Site", Look.save, enabled = !saving && form.name.isNotBlank()) { create() }
                        PushButton("Cancel", Look.cancel) { showCreate = false; error = ""; form = NewSite() }
                    }
                }
            }
        }
    }
}

private fun Modifier.dashedBorder(color: Color): Modifier = drawBehind {
    val w = 1.dp.toPx()
    drawRect(color, style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * w, 3 * w))))
}
