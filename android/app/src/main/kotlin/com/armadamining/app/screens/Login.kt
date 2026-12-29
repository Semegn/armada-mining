package com.armadamining.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.armadamining.app.AppState
import com.armadamining.app.ui.ButtonLook
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Caps
import com.armadamining.app.ui.ErrorBox
import com.armadamining.app.ui.Input
import com.armadamining.app.ui.Logo
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.TextInput
import com.armadamining.app.ui.Txt
import com.armadamining.app.ui.VSpace
import com.armadamining.app.ui.WIDER
import com.armadamining.app.ui.card
import com.armadamining.core.DEMO_EMAIL
import kotlinx.coroutines.launch

private val signIn = ButtonLook(C.stone900, Color.White, null, 0, 10, disabledBg = C.stone400)
private val tryDemo = ButtonLook(Color.White, C.stone700, C.stone300, 0, 10, disabledBg = C.stone100)

@Composable
fun Login(app: AppState) {
    val t = app::t
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    fun enter(address: String, secret: String) {
        error = ""
        loading = true
        app.scope.launch {
            val problem = app.signIn(address, secret)
            loading = false
            if (problem != null) error = problem
        }
    }
    val ready = !loading && email.isNotBlank() && password.isNotEmpty()

    Centred(384) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(64, t("brand.name"))
            VSpace(16)
            Caps(t("brand.name"), size = 20, color = C.stone900, weight = FontWeight.SemiBold, align = TextAlign.Center)
            VSpace(8)
            Txt(t("brand.tagline"), size = 12, color = C.stone500, tracking = WIDER, align = TextAlign.Center)
        }
        VSpace(40)
        Column(Modifier.fillMaxWidth().card().padding(25.dp)) {
            Caps(t("auth.email"), size = 12, color = C.stone600, tracking = WIDER)
            VSpace(4)
            TextInput(email, { email = it }, t("auth.email"), kind = Input.Email, placeholder = "you@example.com", autofill = ContentType.Username + ContentType.EmailAddress)
            VSpace(16)
            Caps(t("auth.password"), size = 12, color = C.stone600, tracking = WIDER)
            VSpace(4)
            TextInput(password, { password = it }, t("auth.password"), kind = Input.Password, placeholder = "••••••••", autofill = ContentType.Password,
                onEnter = { enter(email.trim(), password) })
            VSpace(16)
            if (error.isNotEmpty()) {
                ErrorBox(error, top = 0)
                VSpace(16)
            }
            PushButton(if (loading) t("auth.signingIn") else t("auth.signIn"), signIn, Modifier.fillMaxWidth(), ready) { enter(email.trim(), password) }
            Row(Modifier.padding(top = 24.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(1.dp).background(C.stone200))
                Caps("or", Modifier.padding(horizontal = 12.dp), color = C.stone400)
                Box(Modifier.weight(1f).height(1.dp).background(C.stone200))
            }
            PushButton(if (loading) "Entering Demo…" else "Try Demo Mode", tryDemo, Modifier.fillMaxWidth(), !loading) { enter(DEMO_EMAIL, "") }
        }
        VSpace(24)
        Txt(t("brand.version"), Modifier.fillMaxWidth(), 12, C.stone400, tracking = WIDER, align = TextAlign.Center)
    }
}
