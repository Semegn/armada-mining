package com.armadamining.app.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.armadamining.app.AppState
import com.armadamining.app.ui.ButtonLook
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Caps
import com.armadamining.app.ui.Gap
import com.armadamining.app.ui.LocalWide
import com.armadamining.app.ui.Logo
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.Select
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.WIDER
import com.armadamining.app.ui.bottomLine
import com.armadamining.app.ui.caps
import com.armadamining.app.ui.shrinkToFit
import com.armadamining.core.SUPPORTED_LOCALES
import com.armadamining.core.isPrimarySite
import com.armadamining.core.text
import com.armadamining.core.truthy
import kotlinx.coroutines.launch

/** The open site: demo banner, header, the site's name, its tabs and the open tab. */
@Composable
fun Shell(app: AppState) = Column {
    if (app.demo) DemoBanner(app)
    Header(app)
    SiteNameAndTabs(app)
    Box(Modifier.weight(1f)) {
        val page = app.page
        key(page) { OpenPage(app, page) }
    }
}

@Composable
private fun DemoBanner(app: AppState) = Row(
    Modifier.fillMaxWidth().background(C.amber700).bottomLine(C.amber800).padding(16.dp, 6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val pulse by rememberInfiniteTransition().animateFloat(1f, 0.5f, infiniteRepeatable(tween(1000), RepeatMode.Reverse))
    Box(Modifier.size(6.dp).graphicsLayer { alpha = pulse }.background(Color.White, CircleShape))
    Gap(8)
    Caps("Demo Mode Sandbox (Role: Site Manager)", Modifier.weight(1f), C.stone100, 11, weight = FontWeight.SemiBold)
    Gap(8)
    Box(
        Modifier.clip(RoundedCornerShape(4.dp)).background(C.amber800).border(1.dp, C.amber600, RoundedCornerShape(4.dp))
            .clickable(role = Role.Button) {
                app.scope.launch { if (app.dialogs.confirm("Reset all demo data (logs, transactions) back to initial snapshot?")) app.resetDemoData() }
            }.padding(9.dp, 3.dp),
    ) { Txt(caps("Reset Data"), size = 10, color = C.stone100, weight = FontWeight.Bold, underline = true, tracking = 0.1) }
}

private val switchSites = ButtonLook(C.stone800, C.stone200, C.stone600, 12, 4, 10)
@Composable
private fun Header(app: AppState) = Box(Modifier.fillMaxWidth().background(C.stone900), Alignment.Center) {
    val t = app::t
    Row(Modifier.widthIn(max = 1152.dp).fillMaxWidth().padding(16.dp, 12.dp).shrinkToFit(), verticalAlignment = Alignment.CenterVertically) {
        Logo(28)
        Gap(12)
        Caps(t("brand.name"), Modifier.weight(1f).padding(end = 8.dp), C.stone100, 14, weight = FontWeight.SemiBold)
        Row(Modifier.width(IntrinsicSize.Max), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (app.isSuperAdmin || app.sites.size > 1) PushButton("⇆ Sites", switchSites) { app.switchSite() }
            Select(app.language, SUPPORTED_LOCALES.map { it.code to it.name }, app::chooseLanguage, t("nav.language"), Modifier, header = true)
            if (LocalWide.current.sm) {
                Txt(app.profile?.text("name") ?: "", size = 12, color = C.stone400)
                Caps((app.profile?.text("role") ?: "").replaceFirst('_', ' '), Modifier.background(C.amber700).padding(8.dp, 2.dp), C.stone100, line = 16.sp)
            }
            Box(Modifier.clickable(role = Role.Button) { app.scope.launch { app.signOut() } }) {
                Caps(t("nav.logout"), color = C.stone400, size = 16, tracking = WIDER, line = 16.sp)
            }
        }
    }
}

@Composable
private fun SiteNameAndTabs(app: AppState) = Box(Modifier.fillMaxWidth().background(Color.White).bottomLine(C.stone200), Alignment.Center) {
    val t = app::t
    val site = app.site
    Column(Modifier.widthIn(max = 1152.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.fillMaxWidth().bottomLine(C.stone100).padding(vertical = 12.dp)) {
            Caps(t("nav.currentSite"))
            Txt(site?.text("name")?.ifEmpty { null } ?: "—", size = 16, weight = FontWeight.SemiBold)
            if (site?.truthy("location") == true) Txt(site.text("location") ?: "", size = 12, color = C.stone500)
        }
        val admin = if (app.isSuperAdmin) listOf("inputs" to t("nav.inputs"), "language" to t("nav.language")) else emptyList()
        val tabs = if (isPrimarySite(site)) {
            // Primary sites swap Daily Logs and Weekly for their own tabs; the rest stay the same.
            listOf("dashboard" to t("nav.dashboard"), "sacks" to t("nav.sacks"), "results" to t("nav.results")) +
                (if (app.data.inputs?.truthy("excavator_on") == true) listOf("excavator" to t("nav.excavator")) else emptyList()) +
                listOf("transactions" to t("nav.statement"), "history" to t("nav.history"), "shafts" to t("nav.shafts")) + admin
        } else {
            listOf("dashboard" to t("nav.dashboard"), "daily" to t("nav.daily"), "transactions" to t("nav.statement"), "weekly" to t("nav.weekly"), "history" to t("nav.history")) + admin
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            tabs.forEach { (id, label) ->
                val open = app.page == id
                Box(
                    Modifier.selectable(open, role = Role.Tab) { app.page = id }
                        .bottomLine(if (open) C.amber700 else Color.Transparent, 2.dp).padding(16.dp, 12.dp).padding(bottom = 2.dp),
                ) { Caps(label, color = if (open) C.stone900 else C.stone500, size = 12) }
            }
        }
    }
}

@Composable
private fun OpenPage(app: AppState, page: String) {
    val primary = isPrimarySite(app.site)
    when {
        page == "dashboard" && !primary -> Dashboard(app)
        page == "dashboard" -> PrimaryDashboard(app)
        page == "daily" -> DailyLogs(app)
        page == "weekly" -> WeeklyReport(app)
        page == "sacks" -> SackCounts(app)
        page == "results" -> MillingResults(app)
        page == "excavator" -> if (app.data.inputs?.truthy("excavator_on") == true) ExcavatorLogs(app)
        page == "shafts" -> Shafts(app)
        page == "transactions" -> Statement(app)
        page == "history" -> ChangeHistory(app)
        page == "inputs" -> if (app.isSuperAdmin) InputsPage(app)
        page == "language" -> if (app.isSuperAdmin) TranslationsAdmin(app)
    }
}
